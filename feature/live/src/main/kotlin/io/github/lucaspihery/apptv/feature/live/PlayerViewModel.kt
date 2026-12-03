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
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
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
    /** Catalogue indisponible (réseau…) : message affiché à la place de la grille. */
    val loadError: String? = null,
    /** Nombre de catégories masquées, et si elles sont affichées (grisées) dans le panneau. */
    val hiddenCount: Int = 0,
    val showHidden: Boolean = false,
    /** Proportions de l'image affichée (largeur / hauteur, pixels non carrés compris), 0 si inconnues. */
    val videoAspect: Float = 0f,
    /**
     * Images par seconde du flux, pour caler la fréquence de l'écran. Annoncée par le flux dès le
     * début, sinon mesurée. Gardée d'une chaîne à l'autre jusqu'à la suivante (pas de
     * changement de mode d'affichage à chaque zapping).
     */
    val frameRate: Float? = null,
)

/**
 * Proportions de l'image à l'écran, 0 si inconnues (la vidéo prend alors tout l'écran).
 * Une SD (720 × 576 ou 480) sans forme de pixel annoncée est presque toujours du 16:9
 * anamorphosé : on la laisse occuper l'écran plutôt que de l'afficher en 5:4.
 */
@OptIn(UnstableApi::class)
internal fun displayAspect(size: VideoSize): Float {
    if (size.width <= 0 || size.height <= 0) return 0f
    if (size.width <= 720 && size.pixelWidthHeightRatio == 1f) return 0f
    return size.width * size.pixelWidthHeightRatio / size.height
}

/** Entrées du panneau des catégories, avec le nombre de chaînes (pas de « Toutes les chaînes »). */
internal fun categoryItems(c: LiveCatalog): List<CategoryItem> {
    val counts = HashMap<String?, Int>()
    for (ch in c.channels) counts[ch.categoryId] = (counts[ch.categoryId] ?: 0) + 1
    return buildList {
        add(CategoryItem(VirtualCategories.FAVORITES, FAVORITES_NAME, -1))
        add(CategoryItem(VirtualCategories.HISTORY, HISTORY_NAME, -1))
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

    /** Écran principal ouvert sans chaîne ni catégorie : on reprend la dernière chaîne regardée. */
    private val resumeLast: Boolean = !savedState.contains(ARG_INDEX) && !savedState.contains(ARG_CATEGORY)
    /** Faux quand on arrive par le guide : l'aperçu attend qu'on choisisse une chaîne. */
    val autoplay: Boolean = savedState.contains(ARG_INDEX)
    private var index: Int = savedState.get<Int>(ARG_INDEX) ?: -1
    private var channels: List<LiveChannel> = emptyList()
    private var catalog: LiveCatalog? = null
    /** Chaînes par catégorie, calculé une fois (30 000 chaînes : pas de filtrage à chaque choix). */
    private var byCategory: Map<String?, List<LiveChannel>> = emptyMap()
    private var categoryJob: Job? = null
    /** Toutes les catégories (avec le nombre de chaînes) ; l'écran n'en montre qu'une partie. */
    private var allCategories: List<CategoryItem> = emptyList()
    private var hidden: Set<String> = emptySet()
    private var showHidden = false
    private var favoriteOrder: List<String> = emptyList()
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
        // Direct : démarrage dès 1 s d'image en réserve (2,5 s par défaut), soit un zapping
        // plus rapide. Réserve plafonnée à 30 s (50 s par défaut) : moins de mémoire sur la TV.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500,
            )
            .build()
        // Qualité d'abord. Par défaut, les flux adaptatifs (HLS à plusieurs débits) sont plafonnés
        // à la définition que la TV annonce pour son interface (souvent 1080p sur une dalle 4K) :
        // pas de plafond ici, la TV met à l'échelle elle-même.
        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().clearViewportSizeConstraints())
        }
        // Débit supposé au démarrage : élevé, pour commencer sur la meilleure variante HLS au lieu
        // de monter palier par palier (la sélection redescend si le réseau ne suit pas).
        val bandwidthMeter = DefaultBandwidthMeter.Builder(context)
            .setInitialBitrateEstimate(INITIAL_BITRATE_ESTIMATE)
            .build()
        // Si le décodeur matériel préféré refuse le flux (4K, profil exotique), essayer le suivant
        // plutôt que d'échouer.
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .setTrackSelector(trackSelector)
            .setBandwidthMeter(bandwidthMeter)
            .setLoadControl(loadControl)
            .build()
            .apply {
                playWhenReady = true
                addAnalyticsListener(object : AnalyticsListener {
                    override fun onVideoInputFormatChanged(
                        eventTime: AnalyticsListener.EventTime,
                        format: Format,
                        decoderReuseEvaluation: DecoderReuseEvaluation?,
                    ) {
                        val fps = format.frameRate
                        if (fps != Format.NO_VALUE.toFloat() && fps > 0f) _state.update { it.copy(frameRate = fps) }
                    }
                })
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        _state.update { it.copy(buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE) }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) measureQuality() else measureJob?.cancel()
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        _state.update { it.copy(videoAspect = displayAspect(videoSize)) }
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
            favorites.favorites.collect { favs -> _state.update { it.copy(favorites = favs) } }
        }
        viewModelScope.launch {
            favorites.order.collect { favoriteOrder = it }
        }
        viewModelScope.launch {
            favorites.hiddenCategories.collect { h ->
                hidden = h
                publishCategories()
            }
        }
    }

    /**
     * Charge le catalogue. Au lancement, celui enregistré sur la TV s'affiche tout de suite
     * (et la dernière chaîne reprend) ; le serveur est interrogé ensuite, en arrière-plan.
     * [refresh] : redemande au serveur même si le catalogue est en mémoire.
     */
    fun load(refresh: Boolean = false) {
        _state.update { it.copy(loadError = null) }
        viewModelScope.launch {
            if (!refresh && catalog == null) live.cachedCatalog()?.let { apply(it) }
            val result = live.catalog(refresh)
            val fresh = (result as? CoreResult.Ok)?.value
            if (fresh == null) {
                // Hors ligne avec un catalogue enregistré : on garde celui-ci, sans message.
                if (catalog != null) return@launch
                val message = (result as? CoreResult.Err)?.error?.liveMessage() ?: "Chaînes indisponibles."
                _state.update { it.copy(ready = true, buffering = false, loadError = "$message OK pour réessayer.") }
                return@launch
            }
            if (fresh != catalog) apply(fresh)
        }
    }

    /** Affiche [c] : premier affichage (choix de la liste, reprise) ou mise à jour silencieuse. */
    private suspend fun apply(c: LiveCatalog) {
        val first = catalog == null
        catalog = c
        val favs = favorites.favorites.first()
        val hist = history.history.first()
        favoriteOrder = favorites.order.first()
        hidden = favorites.hiddenCategories.first()
        val (index0, categories) = withContext(Dispatchers.Default) {
            ChannelsViewModel.buildIndex(c).first to categoryItems(c)
        }
        byCategory = index0
        allCategories = categories
        var resume: LiveChannel? = null
        if (first && categoryId == null) {
            resume = if (resumeLast) hist.firstOrNull()?.let { k -> c.channels.firstOrNull { it.key == k } } else null
            // Pas de liste « toutes les chaînes » à l'écran : la liste de la dernière chaîne regardée,
            // sinon « Mes chaînes », sinon la première catégorie visible (ou celle de la chaîne lancée
            // depuis la recherche).
            categoryId = when {
                autoplay -> null
                resume != null -> when {
                    resume.key in favs -> VirtualCategories.FAVORITES
                    resume.categoryId != null && resume.categoryId !in hidden && !byCategory[resume.categoryId].isNullOrEmpty() -> resume.categoryId
                    else -> VirtualCategories.HISTORY
                }
                favs.isNotEmpty() -> VirtualCategories.FAVORITES
                else -> c.categories.firstOrNull { it.id !in hidden && !byCategory[it.id].isNullOrEmpty() }?.id
                    ?: c.categories.firstOrNull { !byCategory[it.id].isNullOrEmpty() }?.id
            }
        }
        val list = playlistOf(c, categoryId, favs, hist)
        // Mise à jour identique (cas courant) : même liste, la grille ne bouge pas.
        if (first || list != channels) {
            channels = list
            val playing = _state.value.channel
            if (!first && playing != null) index = list.indexOfFirst { it.key == playing.key }
        }
        _state.update {
            it.copy(
                channels = channels,
                ready = true,
                categoryId = categoryId,
                playingIndex = if (it.channel == null) -1 else index,
                position = index + 1,
                total = channels.size,
            )
        }
        publishCategories()
        if (!first) return
        val resumeIndex = resume?.let { r -> channels.indexOfFirst { it.key == r.key } } ?: -1
        when {
            channels.isEmpty() && autoplay -> _state.update { it.copy(buffering = false, error = "Chaîne introuvable.") }
            autoplay -> tune(index.coerceIn(0, channels.lastIndex))
            resumeIndex >= 0 -> tune(resumeIndex)
            else -> _state.update { it.copy(buffering = false) }
        }
    }

    /** Catégories du panneau : sans les masquées, sauf si l'utilisateur demande à les voir. */
    private fun publishCategories() {
        val items = allCategories.map { if (it.id in hidden) it.copy(hidden = true) else it }
        val shown = if (showHidden) items else items.filter { !it.hidden }
        _state.update { it.copy(categories = shown, hiddenCount = items.count { c -> c.hidden }, showHidden = showHidden) }
    }

    /** Masque ou réaffiche une catégorie (appui long dans le panneau des catégories). */
    fun toggleHidden(item: CategoryItem) {
        val id = item.id ?: return
        if (id == VirtualCategories.FAVORITES || id == VirtualCategories.HISTORY) return
        val hide = id !in hidden
        hidden = if (hide) hidden + id else hidden - id
        publishCategories()
        viewModelScope.launch { favorites.setCategoryHidden(id, hide) }
    }

    fun toggleShowHidden() {
        showHidden = !showHidden
        publishCategories()
    }

    /**
     * « Mes chaînes » : déplace la chaîne [i] d'un cran ([delta] = -1 ou +1). La liste change
     * tout de suite, l'ordre est enregistré ensuite. Renvoie la nouvelle position.
     */
    fun moveFavorite(i: Int, delta: Int): Int {
        if (categoryId != VirtualCategories.FAVORITES) return i
        val j = i + delta
        if (i !in channels.indices || j !in channels.indices) return i
        val list = channels.toMutableList()
        java.util.Collections.swap(list, i, j)
        channels = list
        val playing = _state.value.channel
        if (playing != null) index = list.indexOfFirst { it.key == playing.key }
        val keys = list.map { it.key }
        favoriteOrder = keys
        _state.update { it.copy(channels = list, playingIndex = if (playing == null) -1 else index, position = index + 1) }
        viewModelScope.launch { favorites.saveOrder(keys) }
        return j
    }

    private suspend fun playlistOf(c: LiveCatalog, id: String?, favs: Set<String>, hist: List<String>): List<LiveChannel> =
        when (id) {
            VirtualCategories.FAVORITES, VirtualCategories.HISTORY -> withContext(Dispatchers.Default) {
                c.playlist(id, favs, hist, favoriteOrder)
            }
            else -> byCategory[id] ?: c.channelsOf(id)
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
        // Retirée depuis « Mes chaînes » : la ligne disparaît tout de suite.
        if (categoryId == VirtualCategories.FAVORITES && channels.any { it.key == channel.key }) {
            val list = channels.filter { it.key != channel.key }
            channels = list
            val playing = _state.value.channel
            index = if (playing == null) -1 else list.indexOfFirst { it.key == playing.key }
            _state.update { it.copy(channels = list, playingIndex = index, position = index + 1, total = list.size) }
        }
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
            // Cadence non annoncée par le flux : la mesure sert aussi à caler la fréquence de l'écran.
            val measuredRate = if (announced == null) quality.fps?.toFloat() else null
            _state.update { it.copy(quality = quality, frameRate = measuredRate ?: it.frameRate) }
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
        private const val MEASURE_SETTLE_MS = 1_500L
        private const val MEASURE_WINDOW_MS = 3_000L
        /** 25 Mbit/s : de quoi viser la 4K dès le départ sur un flux HLS adaptatif. */
        private const val INITIAL_BITRATE_ESTIMATE = 25_000_000L
    }
}
