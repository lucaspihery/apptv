package io.github.lucaspihery.apptv.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.lucaspihery.apptv.core.data.live.EpgRepository
import io.github.lucaspihery.apptv.core.data.live.LiveChannel
import io.github.lucaspihery.apptv.core.data.live.Program
import io.github.lucaspihery.apptv.core.data.live.StreamQuality
import io.github.lucaspihery.apptv.core.designsystem.component.GlassClickable
import io.github.lucaspihery.apptv.core.designsystem.glass.GlassBackground
import io.github.lucaspihery.apptv.core.designsystem.theme.Glass
import io.github.lucaspihery.apptv.core.designsystem.theme.overscanPadding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object GuideTags {
    const val ROW = "guide.row"
    const val CATEGORY = "guide.category"
}

/** Actions du guide : OK sur une ligne, appui long sur OK. */
class GuideActions(
    /** OK : aperçu de la chaîne dans le mini lecteur, ou plein écran si elle y passe déjà. */
    val select: (index: Int) -> Unit,
    val toggleFavorite: (LiveChannel) -> Unit,
    /** Panneau des catégories (touche gauche) : change la liste affichée. */
    val selectCategory: (String?) -> Unit = {},
)

internal const val SLOT_S = 30 * 60L
private val NUMBER_COLUMN = 34.dp

/** Dimensions de la grille : largeur de la colonne des chaînes et durée affichée. */
@Immutable
internal class GuideMetrics(val channelColumn: Dp, val windowS: Long) {
    /** Largeur d'une seconde dans une grille de largeur totale [gridWidth] (colonne des chaînes comprise). */
    fun perSecond(gridWidth: Dp): Dp = (gridWidth - channelColumn).coerceAtLeast(1.dp) / windowS.toFloat()

    companion object {
        /** Guide plein écran : 2 h 30 à partir de la demi-heure en cours. */
        val FULL = GuideMetrics(252.dp, 150 * 60L)

        /** Écran principal (catégories à gauche) : 2 h. */
        val HOME = GuideMetrics(200.dp, 120 * 60L)
    }
}

/** Début de la grille : la demi-heure en cours. */
internal fun windowStartOf(now: Long): Long = now / SLOT_S * SLOT_S
private val ROW_HEIGHT = 44.dp
private val ROW_GAP = 4.dp
private val CELL_GAP = 3.dp
private val CELL_SHAPE = RoundedCornerShape(6.dp)
private val PREVIEW_HEIGHT = 162.dp

/** Ligne et programme sous le curseur (panneau d'informations du haut). */
@Immutable
internal data class GuideFocus(val index: Int, val channel: LiveChannel, val program: Program?, val loaded: Boolean)

/**
 * Heure visée par le curseur du guide, partagée par les lignes : en passant d'une chaîne à
 * l'autre, on reste sur le programme diffusé à la même heure. Pas un état Compose (aucune
 * recomposition quand il bouge).
 */
internal class GuideCursor(var time: Long)

/**
 * Guide des programmes avec mini lecteur : aperçu vidéo en haut à gauche, informations du
 * programme sous le curseur en haut à droite, grille horaire en dessous avec la ligne
 * « maintenant ».
 *
 * Une seule zone focalisable par chaîne (et non une par programme) : gauche / droite
 * déplacent le curseur entre les programmes de la ligne sans changer le focus, ce qui reste
 * fluide et ne perd jamais le focus quand le guide arrive. OK lance l'aperçu, OK à nouveau
 * passe en plein écran. Appui long : « Mes chaînes ».
 *
 * Guide manquant : une seule case discrète par ligne (pas de « pas d'information » répété
 * à chaque demi-heure), et le panneau du haut montre la chaîne.
 */
@Composable
fun GuideScreen(
    state: PlayerUiState,
    epg: EpgRepository,
    preview: @Composable (Modifier) -> Unit,
    actions: GuideActions,
    categoriesOpenAtStart: Boolean = false,
) {
    val metrics = GuideMetrics.FULL
    val now by rememberNowSeconds()
    val windowStart = remember(now / SLOT_S) { windowStartOf(now) }
    var focused by remember { mutableStateOf<GuideFocus?>(null) }
    val cursor = remember { GuideCursor(now) }
    var categoriesOpen by remember { mutableStateOf(categoriesOpenAtStart) }
    // Ligne à focaliser : la chaîne en lecture, recalculée quand la liste change (catégorie).
    val initialRow = remember(state.ready, state.channels) { state.playingIndex.coerceAtLeast(0) }
    val initialFocus = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (initialRow - 2).coerceAtLeast(0))
    LaunchedEffect(state.channels) {
        if (state.channels.isNotEmpty()) list.scrollToItem((initialRow - 2).coerceAtLeast(0))
    }

    GlassBackground {
        Column(Modifier.fillMaxSize().overscanPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().height(PREVIEW_HEIGHT), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                PreviewFrame(state, preview, Modifier.fillMaxHeight().aspectRatio(16f / 9f))
                Details({ focused }, state, now, Modifier.weight(1f).fillMaxHeight())
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    !state.ready -> Hint("Chargement…")
                    state.channels.isEmpty() -> Hint("Aucune chaîne dans cette liste. Gauche : catégories.")
                    else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                        // Échelle calculée une fois pour toute la grille (pas une mesure par ligne).
                        val perSecond = metrics.perSecond(maxWidth)
                        Column(Modifier.fillMaxSize()) {
                        TimeRuler(windowStart, now, metrics, perSecond)
                        LaunchedEffect(state.channels, categoriesOpen) {
                            if (categoriesOpen) return@LaunchedEffect
                            // La ligne visée n'existe qu'après la première mesure de la liste.
                            repeat(3) {
                                withFrameNanos { }
                                if (runCatching { initialFocus.requestFocus() }.isSuccess) return@LaunchedEffect
                            }
                        }
                        LazyColumn(
                            state = list,
                            verticalArrangement = Arrangement.spacedBy(ROW_GAP),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            modifier = Modifier.throttleKeyRepeat(),
                        ) {
                            itemsIndexed(state.channels, contentType = { _, _ -> "row" }) { index, channel ->
                                GuideRow(
                                    index = index,
                                    metrics = metrics,
                                    perSecond = perSecond,
                                    channel = channel,
                                    epg = epg,
                                    windowStart = windowStart,
                                    now = now,
                                    cursor = cursor,
                                    playing = index == state.playingIndex,
                                    favorite = channel.key in state.favorites,
                                    modifier = if (index == initialRow) Modifier.focusRequester(initialFocus) else Modifier,
                                    onFocused = { focused = it },
                                    onClick = { actions.select(index) },
                                    onLongClick = { actions.toggleFavorite(channel) },
                                    onLeftEdge = { categoriesOpen = true },
                                    focusEnabled = !categoriesOpen,
                                )
                            }
                        }
                        }
                    }
                }
                // Liste vide : la touche gauche doit quand même ouvrir les catégories.
                if (state.ready && state.channels.isEmpty() && !categoriesOpen) {
                    val empty = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { empty.requestFocus() } }
                    Box(
                        Modifier
                            .size(1.dp)
                            .focusRequester(empty)
                            .onPreviewKeyEvent { e ->
                                if (e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown) {
                                    categoriesOpen = true
                                    true
                                } else {
                                    false
                                }
                            }
                            .focusable(),
                    )
                }
            }
        }
        if (categoriesOpen) {
            CategoriesPanel(
                categories = state.categories,
                selectedId = state.categoryId,
                onSelect = { id ->
                    categoriesOpen = false
                    actions.selectCategory(id)
                },
                onClose = { categoriesOpen = false },
            )
        }
    }
}

/**
 * Panneau des catégories, par-dessus la gauche du guide (touche gauche, comme sur les
 * lecteurs IPTV courants). OK : afficher la catégorie. Droite ou retour : fermer.
 * Aplat sombre opaque, pas de flou (la vidéo continue dans le mini lecteur).
 */
@Composable
private fun CategoriesPanel(
    categories: List<CategoryItem>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onClose: () -> Unit,
) {
    val p = Glass.palette
    val focus = remember { FocusRequester() }
    val selectedIndex = remember(categories, selectedId) { categories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 3).coerceAtLeast(0))
    LaunchedEffect(Unit) {
        repeat(3) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(340.dp)
                .fillMaxHeight()
                .background(Color(0xF20B0F1A))
                .padding(start = 48.dp, end = 16.dp, top = 27.dp, bottom = 27.dp)
                .onPreviewKeyEvent { e ->
                    when {
                        e.key == Key.Back -> {
                            if (e.type == KeyEventType.KeyUp) onClose()
                            true
                        }
                        e.key == Key.DirectionRight && e.type == KeyEventType.KeyDown -> {
                            onClose()
                            true
                        }
                        e.key == Key.DirectionLeft -> true
                        else -> false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Catégories", style = MaterialTheme.typography.titleLarge, color = p.content, modifier = Modifier.padding(start = 10.dp))
            LazyColumn(
                state = list,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                itemsIndexed(categories, key = { _, c -> c.id ?: "@all" }) { i, c ->
                    GlassClickable(
                        onClick = { onSelect(c.id) },
                        selected = c.id == selectedId,
                        focusedScale = 1.02f,
                        focusedGlow = false,
                        quiet = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(GuideTags.CATEGORY)
                            .then(if (i == selectedIndex) Modifier.focusRequester(focus) else Modifier),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                c.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.Unspecified,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (c.count >= 0) {
                                Text(c.count.toString(), style = MaterialTheme.typography.labelMedium, color = p.contentMuted)
                            }
                        }
                    }
                }
            }
        }
        // Le reste reste visible, assombri.
        Box(Modifier.weight(1f).fillMaxHeight().background(Color.Black.copy(alpha = 0.35f)))
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = Glass.palette.contentMuted, modifier = Modifier.padding(8.dp))
}

/** Cadre du mini lecteur. Fond noir sous l'image (TextureView), jamais de flou. */
@Composable
private fun PreviewFrame(state: PlayerUiState, preview: @Composable (Modifier) -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
        contentAlignment = Alignment.Center,
    ) {
        preview(Modifier.fillMaxSize())
        val message = when {
            state.channel == null -> "OK sur une chaîne pour l'aperçu"
            state.error != null -> state.error
            state.buffering -> "Chargement…"
            else -> null
        }
        if (message != null) {
            Text(
                message,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

/** Panneau du haut : programme sous le curseur (ou la chaîne seule si le guide manque). */
@Composable
private fun Details(focused: () -> GuideFocus?, state: PlayerUiState, now: Long, modifier: Modifier) {
    val p = Glass.palette
    val f = focused()
    Column(modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (f == null) return@Column
        val program = f.program
        Row(verticalAlignment = Alignment.Top) {
            Text(
                program?.title ?: f.channel.name,
                style = MaterialTheme.typography.headlineSmall,
                color = p.content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (f.channel.key in state.favorites) {
                Text("★", style = MaterialTheme.typography.titleLarge, color = p.accent.color, modifier = Modifier.padding(start = 12.dp))
            }
        }
        if (program != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "${formatTime(program.start)} – ${formatTime(program.end)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = p.content.copy(alpha = 0.85f),
                )
                if (program.isOnAir(now)) {
                    ProgressBar(program.progress(now), Modifier.width(96.dp).height(4.dp))
                }
                Text(timing(program, now), style = MaterialTheme.typography.titleSmall, color = p.contentMuted)
            }
            program.description?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = p.contentMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (f.loaded) {
            Text(
                "Aucune information de programme pour cette chaîne.",
                style = MaterialTheme.typography.bodyMedium,
                color = p.contentMuted,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "${f.channel.number ?: (f.index + 1)}",
                style = MaterialTheme.typography.labelLarge,
                color = p.contentMuted,
            )
            Text(
                f.channel.name,
                style = MaterialTheme.typography.labelLarge,
                color = p.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (f.index == state.playingIndex) {
                QualityBadges(state.quality ?: remember(f.channel.name) { StreamQuality.fromName(f.channel.name) })
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (f.index == state.playingIndex) "OK : plein écran" else "OK : aperçu",
                style = MaterialTheme.typography.labelMedium,
                color = p.contentMuted,
            )
        }
    }
}

/** « reste 33 min », « dans 20 min » ou « terminé ». */
internal fun timing(program: Program, now: Long): String = when {
    program.isOnAir(now) -> "reste ${minutesLabel(program.end - now)}"
    program.start > now -> "dans ${minutesLabel(program.start - now)}"
    else -> "terminé"
}

private fun minutesLabel(seconds: Long): String {
    val m = ((seconds + 59) / 60).coerceAtLeast(1)
    return if (m < 60) "$m min" else "${m / 60} h ${(m % 60).toString().padStart(2, '0')}"
}

private val dayFormat = SimpleDateFormat("EEE d MMM", Locale.FRANCE)

private fun formatDay(seconds: Long): String = synchronized(dayFormat) { dayFormat.format(Date(seconds * 1000)) }

@Composable
internal fun TimeRuler(windowStart: Long, now: Long, metrics: GuideMetrics, perSecond: Dp) {
    val p = Glass.palette
    val accent = p.accent.color
    Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${formatDay(now)}  ${formatTime(now)}",
            style = MaterialTheme.typography.labelLarge,
            color = accent,
            maxLines = 1,
            modifier = Modifier.width(metrics.channelColumn).padding(start = 4.dp),
        )
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val slots = (metrics.windowS / SLOT_S).toInt()
            for (i in 0 until slots) {
                Text(
                    formatTime(windowStart + i * SLOT_S),
                    style = MaterialTheme.typography.labelLarge,
                    color = p.contentMuted,
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = perSecond * (i * SLOT_S).toFloat() + 6.dp),
                )
            }
            // Repère « maintenant » sur la règle, prolongé dans la grille par chaque ligne.
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = perSecond * (now - windowStart).toFloat() - 4.dp, y = 4.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
}

/**
 * Ligne du guide : une seule zone focalisable. Gauche au premier programme : [onLeftEdge]
 * s'il est donné (panneau des catégories), sinon le focus part à gauche normalement.
 */
@Composable
internal fun GuideRow(
    index: Int,
    metrics: GuideMetrics,
    /** Échelle de la grille, calculée par le parent (évite un BoxWithConstraints par ligne). */
    perSecond: Dp,
    channel: LiveChannel,
    epg: EpgRepository,
    windowStart: Long,
    now: Long,
    cursor: GuideCursor,
    playing: Boolean,
    favorite: Boolean,
    modifier: Modifier,
    onFocused: (GuideFocus) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onLeftEdge: (() -> Unit)? = null,
    focusEnabled: Boolean = true,
) {
    val p = Glass.palette
    val accent = p.accent.color
    val programs by rememberPrograms(epg, channel, EpgRepository.GRID)
    val windowEnd = windowStart + metrics.windowS
    val visible = remember(programs, windowStart) {
        programs.orEmpty().filter { it.end > windowStart && it.start < windowEnd && it.end > it.start }
    }
    var hasFocus by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    // OK : on ne réagit au relâchement que si l'appui a commencé ici (l'OK qui ouvre le guide
    // depuis le plein écran ne doit pas lancer la chaîne focalisée à l'arrivée).
    var pressed by remember { mutableStateOf(false) }
    var longPressed by remember { mutableStateOf(false) }

    fun programAt(time: Long): Int {
        if (visible.isEmpty()) return 0
        val i = visible.indexOfFirst { time >= it.start && time < it.end }
        if (i >= 0) return i
        val after = visible.indexOfFirst { it.start > time }
        return if (after >= 0) after else visible.lastIndex
    }

    val current = visible.getOrNull(selected)
    LaunchedEffect(hasFocus, current, programs != null) {
        if (hasFocus) onFocused(GuideFocus(index, channel, current, loaded = programs != null))
    }
    // Le guide arrive alors que la ligne a déjà le focus : on recale le curseur sur l'heure visée.
    LaunchedEffect(visible) { if (hasFocus) selected = programAt(cursor.time) }

    Row(
        modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .testTag(GuideTags.ROW)
            .clip(CELL_SHAPE)
            .background(if (hasFocus) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .onFocusChanged {
                if (it.isFocused && !hasFocus) selected = programAt(cursor.time)
                hasFocus = it.isFocused
                if (!it.isFocused) pressed = false
            }
            .onPreviewKeyEvent { e ->
                when (e.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val step = if (e.key == Key.DirectionRight) 1 else -1
                        val next = selected + step
                        if (visible.isNotEmpty() && next in visible.indices) {
                            selected = next
                            val target = visible[selected]
                            cursor.time = if (target.isOnAir(now)) now else maxOf(target.start, windowStart)
                            true
                        } else if (step < 0 && onLeftEdge != null) {
                            onLeftEdge()
                            true
                        } else {
                            // Bord de la grille : le focus peut partir (catégories à gauche).
                            false
                        }
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (e.type == KeyEventType.KeyDown) {
                            if (e.nativeKeyEvent.repeatCount == 0) {
                                pressed = true
                                longPressed = false
                            } else if (e.nativeKeyEvent.repeatCount == 1 && pressed) {
                                longPressed = true
                                onLongClick()
                            }
                        } else if (e.type == KeyEventType.KeyUp) {
                            if (pressed && !longPressed) onClick()
                            pressed = false
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusProperties { canFocus = focusEnabled }
            .focusable(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelHeader(index, channel, playing, favorite, hasFocus, metrics.channelColumn)
        Box(Modifier.weight(1f).fillMaxHeight().padding(vertical = 2.dp)) {
            // Ligne « maintenant », sous les cases pour ne pas barrer les titres.
            Box(
                Modifier
                    .offset(x = perSecond * (now - windowStart).toFloat() - 1.dp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(accent.copy(alpha = 0.85f)),
            )
            when {
                programs == null -> Unit // Chargement : rien, la ligne reste sobre.
                visible.isEmpty() -> NoGuideCell(hasFocus)
                else -> visible.forEachIndexed { i, program ->
                    val from = maxOf(program.start, windowStart)
                    val to = minOf(program.end, windowEnd)
                    ProgramCell(
                        program = program,
                        onAir = program.isOnAir(now),
                        cursor = hasFocus && i == selected,
                        showTime = perSecond * (to - from).toFloat() >= 120.dp,
                        modifier = Modifier
                            .offset(x = perSecond * (from - windowStart).toFloat())
                            .width((perSecond * (to - from).toFloat() - CELL_GAP).coerceAtLeast(4.dp))
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelHeader(index: Int, channel: LiveChannel, playing: Boolean, favorite: Boolean, rowFocused: Boolean, width: Dp) {
    val p = Glass.palette
    val accent = p.accent.color
    Row(
        Modifier.width(width).padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "${channel.number ?: (index + 1)}",
            style = MaterialTheme.typography.labelLarge,
            color = if (rowFocused) accent else p.contentMuted,
            maxLines = 1,
            modifier = Modifier.width(NUMBER_COLUMN).padding(start = 4.dp),
        )
        ChannelLogo(channel, 46.dp, 30.dp)
        Text(
            channel.name,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (rowFocused || playing) FontWeight.Bold else FontWeight.Normal),
            color = if (rowFocused || playing) accent else p.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (favorite) Text("★", style = MaterialTheme.typography.labelLarge, color = accent)
        if (playing) Text("▶", style = MaterialTheme.typography.labelMedium, color = accent)
    }
}

@Composable
private fun ProgramCell(program: Program, onAir: Boolean, cursor: Boolean, showTime: Boolean, modifier: Modifier) {
    val p = Glass.palette
    val accent = p.accent.color
    val fill = when {
        cursor -> accent
        onAir -> Color.White.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.07f)
    }
    Box(modifier.clip(CELL_SHAPE).background(fill), contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                program.title,
                style = MaterialTheme.typography.labelLarge,
                color = if (cursor) Color.White else p.content.copy(alpha = if (onAir) 1f else 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (showTime) {
                Text(
                    formatTime(program.start),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (cursor) Color.White.copy(alpha = 0.8f) else p.contentMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Chaîne sans guide : une seule case discrète sur toute la largeur. */
@Composable
private fun NoGuideCell(rowFocused: Boolean) {
    val p = Glass.palette
    Box(
        Modifier
            .fillMaxSize()
            .padding(end = CELL_GAP)
            .clip(CELL_SHAPE)
            .background(if (rowFocused) p.accent.color.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.04f)),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            "Programme non communiqué",
            style = MaterialTheme.typography.labelMedium.copy(fontStyle = FontStyle.Italic),
            color = if (rowFocused) Color.White else p.contentMuted.copy(alpha = 0.7f),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}

/**
 * Touche haut/bas maintenue : au plus une ligne toutes les [minIntervalMs] ms. Sans cela,
 * les répétitions de la télécommande s'empilent plus vite que la TV ne compose les lignes,
 * et la liste continue de défiler après le relâchement (latence ressentie).
 */
internal fun Modifier.throttleKeyRepeat(minIntervalMs: Long = 60L): Modifier = composed {
    val last = remember { LongArray(1) }
    onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (e.key != Key.DirectionUp && e.key != Key.DirectionDown) return@onPreviewKeyEvent false
        val t = e.nativeKeyEvent.eventTime
        if (e.nativeKeyEvent.repeatCount > 0 && t - last[0] < minIntervalMs) return@onPreviewKeyEvent true
        last[0] = t
        false
    }
}
