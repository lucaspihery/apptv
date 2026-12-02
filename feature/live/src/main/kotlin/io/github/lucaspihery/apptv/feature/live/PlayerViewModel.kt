package io.github.lucaspihery.apptv.feature.live

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lucaspihery.apptv.core.data.account.AccountRepository
import io.github.lucaspihery.apptv.core.data.core.CoreResult
import io.github.lucaspihery.apptv.core.data.live.LiveCatalog
import io.github.lucaspihery.apptv.core.data.live.LiveChannel
import io.github.lucaspihery.apptv.core.data.live.VirtualCategories
import io.github.lucaspihery.apptv.core.data.live.EpgRepository
import io.github.lucaspihery.apptv.core.data.live.FavoritesRepository
import io.github.lucaspihery.apptv.core.data.live.LiveRepository
import io.github.lucaspihery.apptv.core.data.live.Program
import io.github.lucaspihery.apptv.core.data.live.StreamQuality
import io.github.lucaspihery.apptv.core.data.live.WatchHistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlayerUiState(
    val channel: LiveChannel? = null,
    /** Position dans la liste de zapping (1-based) et taille de cette liste. */
    val position: Int = 0,
    val total: Int = 0,
    val buffering: Boolean = true,
    val error: String? = null,
    /** Programme en cours puis suivants (guide), vide si inconnu. */
    val programs: List<Program> = emptyList(),
    /** Qualité mesurée du flux en cours (définition, images par seconde), `null` avant la mesure. */
    val quality: StreamQuality? = null,
    /** Liste de zapping (guide en mini lecteur). */
    val channels: List<LiveChannel> = emptyList(),
    /** Index de la chaîne en lecture dans [channels], -1 si rien n'est lancé. */
    val playingIndex: Int = -1,
    val favorites: Set<String> = emptySet(),
    /** Liste chargée (le guide peut s'afficher). */
    val ready: Boolean = false,
    /** Panneau des catégories du guide (Mes chaînes, Historique, Toutes, puis les catégories). */
    val categories: List<CategoryItem> = emptyList(),
    val categoryId: String? = null,
    /** Premières chaînes de « Mes chaînes », montrées avant le choix d'une chaîne. */
    val favoriteChannels: List<LiveChannel> = emptyList(),
    /** Catalogue indisponible (réseau…) : message affiché à la place de la grille. */
    val loadError: String? = null,
)

/** Entrées du panneau des catégories, avec le nombre de chaînes. */
internal fun categoryItems(c: LiveCatalog): List<CategoryItem> {
    val counts = HashMap<String?, Int>()
    for (ch in c.channels) counts[ch.categoryId] = (counts[ch.categoryId] ?: 0) + 1
    return buildList {
        add(CategoryItem(VirtualCategories.FAVORITES, FAVORITES_NAME, -1))
        add(CategoryItem(VirtualCategories.HISTORY, HISTORY_NAME, -1))
        add(CategoryItem(null, ALL, c.channels.size))
        for (cat in c.categories) add(CategoryItem(cat.id, cat.name, counts[cat.id] ?: 0))
    }
}

/**
 * Lecteur du direct. Arguments de navigation : `categoryId` (null = toutes) et
 * `index` dans la liste de cette catégorie. Haut/bas zappent dans cette liste.
 * Sans `index` (ouverture du guide depuis le menu), rien n'est lancé avant le choix d'une chaîne.
 */
@OptIn(UnstableApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext context: Context,
    savedState: SavedStateHandle,
    private val live: LiveRepository,
    private val favorites: FavoritesRepository,
    val epg: EpgRepository,
    private val history: WatchHistoryRepository,
    private val accounts: AccountRepository,
) : ViewModel() {

    private var categoryId: String? = savedState.get<String>(ARG_CATEGORY)?.takeIf { it.isNotEmpty() }
    /** Faux quand on arrive par le guide : l'aperçu attend qu'on choisisse une chaîne. */
    val autoplay: Boolean = savedState.contains(ARG_INDEX)
    private var index: Int = savedState.get<Int>(ARG_INDEX) ?: -1
    private var channels: List<LiveChannel> = emptyList()
    private var catalog: LiveCatalog? = null
    /** Chaînes par catégorie, calculé une fois (30 000 chaînes : pas de filtrage à chaque choix). */
    private var byCategory: Map<String?, List<LiveChannel>> = emptyMap()
    private var categoryJob: Job? = null
    private var stopped = false
    private var tuneJob: Job? = null
    private var epgJob: Job? = null
    private var historyJob: Job? = null
    private var measureJob: Job? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    val player: ExoPlayer = run {
        // Beaucoup de serveurs Xtream redirigent de http vers https (ou l'inverse).
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(USER_AGENT)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .build()
            .apply {
                playWhenReady = true
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        _state.update { it.copy(buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE) }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) measureQuality() else measureJob?.cancel()
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        // Changement de définition en cours de route (HLS adaptatif) : nouvelle mesure.
                        if (videoSize.height > 0 && _state.value.quality?.height != videoSize.height && isPlaying) measureQuality()
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        // Le message d'ExoPlayer peut contenir l'URL : on n'affiche que le code.
                        _state.update { it.copy(buffering = false, error = "Lecture impossible (${error.errorCodeName}).") }
                    }
                })
            }
    }

    init {
        load()
        viewModelScope.launch {
            favorites.favorites.collect { favs ->
                val c = catalog
                val favChannels = if (c == null) emptyList() else withContext(Dispatchers.Default) { favoritesOf(c, favs) }
                _state.update { it.copy(favorites = favs, favoriteChannels = favChannels) }
            }
        }
    }

    /** Charge le catalogue (gardé en mémoire par le dépôt) ; [refresh] le redemande au serveur. */
    fun load(refresh: Boolean = false) {
        _state.update { it.copy(loadError = null) }
        viewModelScope.launch {
            val result = live.catalog(refresh)
            val catalog = (result as? CoreResult.Ok)?.value
            if (catalog == null) {
                val message = (result as? CoreResult.Err)?.error?.liveMessage() ?: "Chaînes indisponibles."
                _state.update { it.copy(ready = true, buffering = false, loadError = "$message OK pour réessayer.") }
                return@launch
            }
            this@PlayerViewModel.catalog = catalog
            val favs = favorites.favorites.first()
            val hist = history.history.first()
            val (index0, categories, favChannels) = withContext(Dispatchers.Default) {
                Triple(ChannelsViewModel.buildIndex(catalog).first, categoryItems(catalog), favoritesOf(catalog, favs))
            }
            byCategory = index0
            channels = playlistOf(catalog, categoryId, favs, hist)
            _state.update {
                it.copy(
                    channels = channels,
                    ready = true,
                    categories = categories,
                    categoryId = categoryId,
                    favoriteChannels = favChannels,
                )
            }
            when {
                channels.isEmpty() && autoplay -> _state.update { it.copy(buffering = false, error = "Chaîne introuvable.") }
                autoplay -> tune(index.coerceIn(0, channels.lastIndex))
                else -> _state.update { it.copy(buffering = false) }
            }
        }
    }

    private suspend fun playlistOf(c: LiveCatalog, id: String?, favs: Set<String>, hist: List<String>): List<LiveChannel> =
        when (id) {
            VirtualCategories.FAVORITES, VirtualCategories.HISTORY -> withContext(Dispatchers.Default) { c.playlist(id, favs, hist) }
            else -> byCategory[id] ?: c.channelsOf(id)
        }

    private fun favoritesOf(c: LiveCatalog, favs: Set<String>): List<LiveChannel> =
        if (favs.isEmpty()) emptyList() else c.channels.asSequence().filter { it.key in favs }.take(MAX_FAVORITES_SHOWN).toList()

    /** Écran principal, avant toute lecture : lance une chaîne de « Mes chaînes ». */
    fun playChannel(channel: LiveChannel) {
        val i = channels.indexOfFirst { it.key == channel.key }
        if (i >= 0) {
            tune(i)
            return
        }
        // Absente de la liste affichée : on passe sur « Mes chaînes » pour pouvoir zapper dedans.
        selectCategoryThen(VirtualCategories.FAVORITES) { list ->
            val j = list.indexOfFirst { it.key == channel.key }
            if (j >= 0) tune(j)
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            player.stop()
            accounts.logout()
            onDone()
        }
    }

    /** Écran caché (autre écran, appli en arrière-plan) : on coupe le flux (une connexion par compte chez beaucoup de fournisseurs). */
    fun onStop() {
        if (_state.value.channel == null) return
        stopped = true
        tuneJob?.cancel()
        player.stop()
    }

    fun onStart() {
        if (!stopped) return
        stopped = false
        retry()
    }

    /** Guide : lance la chaîne [i] dans le mini lecteur (rien si elle passe déjà). */
    fun select(i: Int) {
        if (i !in channels.indices) return
        if (i == index && _state.value.channel != null && _state.value.error == null) return
        tune(i)
    }

    /**
     * Panneau des catégories du guide : remplace la liste de zapping. La chaîne en cours
     * continue ; elle garde sa place si elle fait partie de la nouvelle liste.
     */
    fun selectCategory(id: String?) = selectCategoryThen(id) {}

    private fun selectCategoryThen(id: String?, then: (List<LiveChannel>) -> Unit) {
        val c = catalog ?: return
        categoryJob?.cancel()
        categoryJob = viewModelScope.launch {
            val list = playlistOf(c, id, favorites.favorites.first(), history.history.first())
            categoryId = id
            channels = list
            val playing = _state.value.channel
            index = if (playing == null) -1 else list.indexOfFirst { it.key == playing.key }
            _state.update {
                it.copy(
                    channels = list,
                    categoryId = id,
                    playingIndex = index,
                    position = index + 1,
                    total = list.size,
                    error = if (it.channel == null) null else it.error,
                )
            }
            then(list)
        }
    }

    fun toggleFavorite(channel: LiveChannel) {
        viewModelScope.launch { favorites.toggle(channel) }
    }

    fun next() = zap(+1)
    fun previous() = zap(-1)

    /** Relance la chaîne courante (après une erreur). */
    fun retry() {
        if (index in channels.indices) tune(index)
    }

    private fun zap(step: Int) {
        if (channels.isEmpty()) return
        // Chaîne absente de la liste choisie dans le guide : on repart du début de cette liste.
        if (index !in channels.indices) return tune(0)
        if (channels.size < 2) return
        tune(Math.floorMod(index + step, channels.size))
    }

    private fun tune(i: Int) {
        index = i
        val channel = channels[i]
        _state.update {
            it.copy(
                channel = channel,
                position = i + 1,
                total = channels.size,
                buffering = true,
                error = null,
                programs = epg.cached(channel).orEmpty(),
                quality = null,
                playingIndex = i,
            )
        }
        tuneJob?.cancel()
        epgJob?.cancel()
        measureJob?.cancel()
        historyJob?.cancel()
        // Dans l'historique seulement si on reste sur la chaîne : un zapping rapide ne le remplit pas.
        historyJob = viewModelScope.launch {
            delay(HISTORY_AFTER_MS)
            history.recordWatched(channel)
        }
        epgJob = viewModelScope.launch {
            val programs = epg.programs(channel)
            _state.update { if (it.channel === channel) it.copy(programs = programs) else it }
        }
        tuneJob = viewModelScope.launch {
            val url = live.streamUrl(channel)
            if (url == null) {
                _state.update { it.copy(buffering = false, error = "Adresse du flux indisponible.") }
                return@launch
            }
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
        }
    }

    /**
     * Mesure la qualité réelle : hauteur de l'image décodée et cadence. La cadence vient du
     * format si le flux l'annonce, sinon du nombre d'images affichées pendant quelques secondes.
     */
    private fun measureQuality() {
        val channel = _state.value.channel ?: return
        measureJob?.cancel()
        measureJob = viewModelScope.launch {
            delay(MEASURE_SETTLE_MS)
            val start = renderedFrames() ?: return@launch
            val t0 = SystemClock.elapsedRealtime()
            delay(MEASURE_WINDOW_MS)
            val end = renderedFrames() ?: return@launch
            val elapsed = SystemClock.elapsedRealtime() - t0
            val height = player.videoSize.height.takeIf { it > 0 } ?: player.videoFormat?.height ?: return@launch
            val announced = player.videoFormat?.frameRate?.takeIf { it != Format.NO_VALUE.toFloat() && it > 0f }
            val counted = if (elapsed > 0) (end - start) * 1000f / elapsed else Float.NaN
            val quality = StreamQuality(height, StreamQuality.snapFps(announced ?: counted), measured = true)
            if (_state.value.channel !== channel) return@launch
            _state.update { it.copy(quality = quality) }
            history.recordQuality(channel, quality)
        }
    }

    private fun renderedFrames(): Int? = player.videoDecoderCounters?.run {
        ensureUpdated()
        renderedOutputBufferCount
    }

    override fun onCleared() {
        player.release()
    }

    companion object {
        const val ARG_CATEGORY = "categoryId"
        const val ARG_INDEX = "index"
        private const val USER_AGENT = "apptv/0.1 (Android TV)"
        private const val HISTORY_AFTER_MS = 5_000L
        private const val MAX_FAVORITES_SHOWN = 8
        private const val MEASURE_SETTLE_MS = 1_500L
        private const val MEASURE_WINDOW_MS = 3_000L
    }
}
