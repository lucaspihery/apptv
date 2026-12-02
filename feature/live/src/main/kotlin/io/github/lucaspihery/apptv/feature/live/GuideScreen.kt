package io.github.lucaspihery.apptv.feature.live

import io.github.lucaspihery.apptv.core.designsystem.theme.GlassShapes
import io.github.lucaspihery.apptv.core.designsystem.glass.GlassPanel
import io.github.lucaspihery.apptv.core.designsystem.component.GlassButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.animateScrollBy
import io.github.lucaspihery.apptv.core.designsystem.theme.GlassEffects
import io.github.lucaspihery.apptv.core.designsystem.component.Splash
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.tv.material3.Icon
import io.github.lucaspihery.apptv.core.data.live.VirtualCategories
import io.github.lucaspihery.apptv.core.designsystem.icon.AppIcons
import kotlinx.coroutines.delay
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
    val openSearch: () -> Unit = {},
    val logout: () -> Unit = {},
    /** Catalogue indisponible : OK pour le redemander. */
    val reload: () -> Unit = {},
    /** « Mes chaînes » : déplace la chaîne d'un cran, renvoie sa nouvelle position. */
    val moveFavorite: (index: Int, delta: Int) -> Int = { i, _ -> i },
    /** Appui long sur une catégorie : la masquer ou la réafficher. */
    val toggleHidden: (CategoryItem) -> Unit = {},
    /** Afficher (grisées) ou non les catégories masquées dans le panneau. */
    val toggleShowHidden: () -> Unit = {},
)

/** Fenêtre ouverte au-dessus du guide (à la place de la grille). */
private sealed interface GuideOverlay {
    /** Appui long dans « Mes chaînes » : déplacer ou retirer. */
    data class ChannelMenu(val index: Int, val channel: LiveChannel) : GuideOverlay

    /** OK sur un programme à venir : sa fiche. */
    data class ProgramInfo(val index: Int, val channel: LiveChannel, val program: Program) : GuideOverlay
}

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
private val PREVIEW_HEIGHT = 150.dp

/** Ligne et programme sous le curseur (panneau d'informations du haut). */
@Immutable
internal data class GuideFocus(val index: Int, val channel: LiveChannel, val program: Program?, val loaded: Boolean)

/**
 * Heure visée par le curseur du guide, partagée par les lignes : en passant d'une chaîne à
 * l'autre, on reste sur le programme diffusé à la même heure. Pas un état Compose (aucune
 * recomposition quand il bouge).
 */
internal class GuideCursor(var time: Long)

/** Panneaux de gauche : aucun, catégories, ou catégories + menu (Toutes, Mes chaînes…). */
internal object GuidePanel {
    const val NONE = 0
    const val CATEGORIES = 1
    const val MENU = 2
}

private val MENU_WIDTH = 200.dp
private val CATEGORIES_WIDTH = 270.dp

/**
 * Marge à gauche de chaque panneau. Ouvert, un panneau est collé au bord de la zone qui le
 * rogne (clipToBounds) : sans cette marge, l'élément agrandi au focus et sa bordure
 * d'accent débordent à gauche et sont coupés.
 */
private val PANEL_EDGE = 8.dp
private const val PANEL_ANIM_MS = 220
private const val CATEGORY_SETTLE_MS = 300L
private const val DETAILS_FADE_MS = 160
private const val DETAILS_FADE_FROM = 0.3f

/** Glissement du curseur d'un programme à l'autre (gauche / droite). */
private const val CURSOR_GLIDE_MS = 140

/** Apparition des programmes arrivés du serveur après l'affichage de la ligne. */
private const val PROGRAMS_FADE_MS = 160

/** Défilement à focus fixe : la ligne focalisée se place à cette hauteur de la grille (0 = haut). */
private const val FOCUS_PIVOT = 0.3f

private const val TOAST_MS = 1_800L
private const val OVERLAY_SLIDE_MS = 200
private val OVERLAY_SLIDE_DISTANCE = 64.dp
private const val TOAST_ANIM_MS = 180

/** Aperçu en chargement : le logo n'apparaît que si le chargement dure (pas de clignotement). */
internal const val TUNING_FADE_MS = 160
internal const val TUNING_DELAY_MS = 150

private const val ROW_GLOW_MS = 140
private const val LOGO_FOCUS_SCALE = 1.1f

/**
 * Écran principal : le guide des programmes, avec le nom de l'appli en haut à gauche et les
 * boutons (recherche, paramètres, compte) en haut à droite. En dessous : mini lecteur (absent
 * tant qu'aucune chaîne n'est lancée, les informations prennent alors sa place) et informations du
 * programme sous le curseur, puis la grille horaire avec la ligne « maintenant ».
 *
 * Gauche au premier programme : tout le guide glisse vers la droite et les catégories
 * apparaissent ; gauche à nouveau : le menu (Mes chaînes, Historique, Recherche).
 * Droite ou retour referment un niveau. Seul un décalage horizontal est animé (phase de
 * placement, ni recomposition ni flou), ce qui reste fluide sur une TV modeste.
 *
 * Une seule zone focalisable par chaîne (et non une par programme) : gauche / droite
 * déplacent le curseur entre les programmes de la ligne sans changer le focus. OK lance
 * l'aperçu, OK à nouveau passe en plein écran. Appui long : « Mes chaînes ».
 *
 * Guide manquant : une seule case discrète par ligne, et le panneau du haut montre la chaîne.
 */
@Composable
fun GuideScreen(
    state: PlayerUiState,
    epg: EpgRepository,
    preview: @Composable (Modifier) -> Unit,
    actions: GuideActions,
    panelAtStart: Int = GuidePanel.NONE,
    /**
     * Position de la grille. Gardée par l'appelant pour la retrouver telle quelle en revenant
     * du plein écran (le guide quitte alors la composition).
     */
    list: LazyListState = rememberLazyListState(initialFirstVisibleItemIndex = (state.playingIndex - 2).coerceAtLeast(0)),
    /** Position du mini lecteur à l'écran (pixels de la fenêtre), pour l'agrandir vers le plein écran. */
    onPreviewBounds: (Rect) -> Unit = {},
) {
    val metrics = GuideMetrics.FULL
    val now by rememberNowSeconds()
    val windowStart = remember(now / SLOT_S) { windowStartOf(now) }
    var focused by remember { mutableStateOf<GuideFocus?>(null) }
    val cursor = remember { GuideCursor(now) }
    var panel by remember { mutableIntStateOf(panelAtStart) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    // Ligne qui reprend le focus : la chaîne en lecture, ou celle d'où l'on a ouvert les panneaux.
    // Suit le focus (une mise à jour du catalogue ne le renvoie pas ailleurs) ; remis sur la chaîne
    // en lecture quand on change de liste.
    var focusRow by remember(state.ready, state.categoryId) { mutableIntStateOf(state.playingIndex.coerceAtLeast(0)) }
    var overlay by remember { mutableStateOf<GuideOverlay?>(null) }
    // « Mes chaînes » : clé de la chaîne en cours de déplacement.
    var moving by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val rowFocus = remember { FocusRequester() }
    // Clés stables : au changement de liste (catégorie, favori retiré), chaque ligne garde son état.
    val rowKeys = remember(state.channels) { uniqueKeys(state.channels) }
    LaunchedEffect(state.channels) {
        if (state.channels.isNotEmpty() && focusRow !in list.layoutInfo.visibleItemsInfo.map { it.index }) {
            list.scrollToItem((focusRow - 2).coerceAtLeast(0))
        }
    }
    LaunchedEffect(panel, sheet, overlay, state.channels) {
        if (panel != GuidePanel.NONE || sheet != Sheet.NONE || overlay != null) return@LaunchedEffect
        // La ligne visée n'existe qu'après la première mesure de la liste.
        repeat(3) {
            withFrameNanos { }
            if (runCatching { rowFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    // Message discret après un appui long (« Ajouté à Mes chaînes »).
    var toastText by remember { mutableStateOf("") }
    var toastVisible by remember { mutableStateOf(false) }
    var toastTick by remember { mutableIntStateOf(0) }
    var toastStar by remember { mutableStateOf(false) }
    fun notify(text: String, star: Boolean = false) {
        toastText = text
        toastStar = star
        toastTick++
    }
    LaunchedEffect(toastTick) {
        if (toastTick == 0) return@LaunchedEffect
        toastVisible = true
        delay(TOAST_MS)
        toastVisible = false
    }
    val shift by animateDpAsState(
        targetValue = when (panel) {
            GuidePanel.NONE -> 0.dp
            GuidePanel.CATEGORIES -> CATEGORIES_WIDTH
            else -> CATEGORIES_WIDTH + MENU_WIDTH
        },
        animationSpec = tween(PANEL_ANIM_MS),
        label = "panneaux",
    )

    GlassBackground {
        if (!state.ready) {
            // Catalogue en cours de chargement : écran de démarrage plutôt qu'une grille vide.
            Splash()
            return@GlassBackground
        }
        Column(Modifier.fillMaxSize().overscanPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(
                searchSelected = false,
                sheet = sheet,
                onSearch = actions.openSearch,
                onSettings = { sheet = if (sheet == Sheet.SETTINGS) Sheet.NONE else Sheet.SETTINGS },
                onAccount = { sheet = if (sheet == Sheet.ACCOUNT) Sheet.NONE else Sheet.ACCOUNT },
            )
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                val shownOverlay = overlay
                if (sheet != Sheet.NONE) {
                    SheetPanel(sheet, actions.logout, close = { sheet = Sheet.NONE })
                } else if (shownOverlay != null) {
                    OverlayPanel(
                        overlay = shownOverlay,
                        now = now,
                        close = { overlay = null },
                        watch = { i ->
                            overlay = null
                            actions.select(i)
                        },
                        startMove = { channel ->
                            overlay = null
                            moving = channel.key
                        },
                        remove = { channel ->
                            overlay = null
                            actions.toggleFavorite(channel)
                            notify("Retiré de Mes chaînes", star = true)
                        },
                    )
                } else {
                    SidePanels(
                        state = state,
                        panel = panel,
                        setPanel = { panel = it },
                        actions = actions,
                        notify = { notify(it) },
                        modifier = Modifier
                            .offset { IntOffset((shift - CATEGORIES_WIDTH - MENU_WIDTH).roundToPx(), 0) }
                            .width(CATEGORIES_WIDTH + MENU_WIDTH)
                            .fillMaxHeight(),
                    )
                    Column(
                        Modifier
                            .fillMaxSize()
                            .offset { IntOffset(shift.roundToPx(), 0) },
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(Modifier.fillMaxWidth().height(PREVIEW_HEIGHT), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            // Pas encore de chaîne lancée : pas de cadre vide, les informations prennent la place.
                            if (state.channel != null) {
                                PreviewFrame(
                                    state,
                                    preview,
                                    Modifier
                                        .fillMaxHeight()
                                        .aspectRatio(16f / 9f)
                                        .onGloballyPositioned { onPreviewBounds(it.boundsInRoot()) },
                                )
                            }
                            Details({ focused }, state, now, Modifier.weight(1f).fillMaxHeight())
                        }
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            when {
                                state.loadError != null -> EmptyList(
                                    icon = AppIcons.Warning,
                                    title = "Chaînes indisponibles",
                                    text = state.loadError,
                                    onOk = actions.reload,
                                ) { panel = GuidePanel.CATEGORIES }
                                state.channels.isEmpty() -> {
                                    val (icon, title, text) = emptyMessage(state.categoryId)
                                    EmptyList(icon, title, text, onOk = {}) { panel = GuidePanel.CATEGORIES }
                                }
                                else -> BoxWithConstraints(
                                    Modifier
                                        .fillMaxSize()
                                        .onPreviewKeyEvent { e ->
                                            val key = moving ?: return@onPreviewKeyEvent false
                                            when (e.key) {
                                                Key.DirectionUp, Key.DirectionDown -> {
                                                    if (e.type == KeyEventType.KeyDown) {
                                                        val from = state.channels.indexOfFirst { it.key == key }
                                                        if (from >= 0) {
                                                            val delta = if (e.key == Key.DirectionUp) -1 else 1
                                                            val to = actions.moveFavorite(from, delta)
                                                            if (to != from) {
                                                                focusRow = to
                                                                scope.launch { list.keepVisible(to, delta) }
                                                            }
                                                        }
                                                    }
                                                    true
                                                }
                                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back -> {
                                                    if (e.type == KeyEventType.KeyUp) {
                                                        moving = null
                                                        notify("Ordre de Mes chaînes enregistré")
                                                    }
                                                    true
                                                }
                                                Key.DirectionLeft, Key.DirectionRight -> true
                                                else -> false
                                            }
                                        },
                                ) {
                                    // Échelle calculée une fois pour toute la grille (pas une mesure par ligne).
                                    val perSecond = metrics.perSecond(maxWidth)
                                    Column(Modifier.fillMaxSize()) {
                                        TimeRuler(windowStart, now, metrics, perSecond)
                                        FixedFocusScroll {
                                        LazyColumn(
                                            state = list,
                                            verticalArrangement = Arrangement.spacedBy(ROW_GAP),
                                            contentPadding = PaddingValues(vertical = 4.dp),
                                            modifier = Modifier
                                                .throttleKeyRepeat()
                                                .fadingEdges(list, enabled = Glass.effects != GlassEffects.REDUCED),
                                        ) {
                                            itemsIndexed(
                                                state.channels,
                                                key = { i, _ -> rowKeys[i] },
                                                contentType = { _, _ -> "row" },
                                            ) { index, channel ->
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
                                                    modifier = if (index == focusRow) Modifier.focusRequester(rowFocus) else Modifier,
                                                    onFocused = {
                                                        focused = it
                                                        focusRow = it.index
                                                    },
                                                    moving = channel.key == moving,
                                                    onFutureProgram = { program ->
                                                        overlay = GuideOverlay.ProgramInfo(index, channel, program)
                                                    },
                                                    onClick = { actions.select(index) },
                                                    onLongClick = {
                                                        if (state.categoryId == VirtualCategories.FAVORITES) {
                                                            overlay = GuideOverlay.ChannelMenu(index, channel)
                                                        } else {
                                                            val adding = channel.key !in state.favorites
                                                            actions.toggleFavorite(channel)
                                                            notify(if (adding) "Ajouté à Mes chaînes" else "Retiré de Mes chaînes", star = true)
                                                        }
                                                    },
                                                    onLeftEdge = {
                                                        focusRow = index
                                                        panel = GuidePanel.CATEGORIES
                                                    },
                                                    focusEnabled = panel == GuidePanel.NONE,
                                                )
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = toastVisible || moving != null,
            enter = fadeIn(tween(TOAST_ANIM_MS)) + slideInVertically(tween(TOAST_ANIM_MS)) { it / 2 },
            exit = fadeOut(tween(TOAST_ANIM_MS)),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
        ) {
            if (moving != null) Toast("Haut / bas : déplacer · OK : terminer", star = false) else Toast(toastText, toastStar)
        }
    }
}

/** Petit message en bas de l'écran : aplat sombre, sans ombre ni flou. */
@Composable
private fun Toast(text: String, star: Boolean) {
    val p = Glass.palette
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.72f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (star) Icon(AppIcons.Favorites, contentDescription = null, tint = p.accent.color, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

/**
 * Fenêtre au-dessus du guide, à droite (comme Paramètres) : menu d'une chaîne de « Mes
 * chaînes » ou fiche d'un programme. Elle glisse depuis la droite ; retour la ferme.
 */
@Composable
private fun OverlayPanel(
    overlay: GuideOverlay,
    now: Long,
    close: () -> Unit,
    watch: (index: Int) -> Unit,
    startMove: (LiveChannel) -> Unit,
    remove: (LiveChannel) -> Unit,
) {
    val p = Glass.palette
    val focus = remember { FocusRequester() }
    LaunchedEffect(overlay) {
        repeat(3) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) { slide.animateTo(0f, tween(OVERLAY_SLIDE_MS, easing = FastOutSlowInEasing)) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = slide.value * OVERLAY_SLIDE_DISTANCE.toPx()
                alpha = 1f - slide.value
            }
            .onPreviewKeyEvent {
                if (it.key != Key.Back) return@onPreviewKeyEvent false
                if (it.type == KeyEventType.KeyUp) close()
                true
            },
        contentAlignment = Alignment.TopEnd,
    ) {
        GlassPanel(Modifier.width(560.dp), shape = GlassShapes.card, contentPadding = 24.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (overlay) {
                    is GuideOverlay.ChannelMenu -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            ChannelLogo(overlay.channel, 64.dp, 40.dp)
                            Text(overlay.channel.name, style = MaterialTheme.typography.headlineMedium, color = p.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            "Déplacer : haut et bas changent sa place dans Mes chaînes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.contentMuted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassButton(text = "Déplacer", onClick = { startMove(overlay.channel) }, modifier = Modifier.focusRequester(focus))
                            GlassButton(text = "Retirer de Mes chaînes", onClick = { remove(overlay.channel) })
                            GlassButton(text = "Annuler", onClick = close)
                        }
                    }
                    is GuideOverlay.ProgramInfo -> {
                        val program = overlay.program
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ChannelLogo(overlay.channel, 56.dp, 34.dp)
                            Text(overlay.channel.name, style = MaterialTheme.typography.titleMedium, color = p.contentMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(program.title, style = MaterialTheme.typography.headlineMedium, color = p.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${formatDay(program.start)} · ${formatTime(program.start)} – ${formatTime(program.end)} · ${durationLabel(program.end - program.start)} · ${timing(program, now)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = p.accent.color,
                        )
                        Text(
                            program.description?.takeIf { it.isNotBlank() } ?: "Pas de description pour ce programme.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = p.content.copy(alpha = 0.85f),
                            maxLines = 10,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                            GlassButton(text = "Regarder la chaîne", onClick = { watch(overlay.index) }, modifier = Modifier.focusRequester(focus))
                            GlassButton(text = "Fermer", onClick = close)
                        }
                    }
                }
            }
        }
    }
}

/** « 1 h 45 » ou « 50 min ». */
private fun durationLabel(seconds: Long): String {
    val m = (seconds / 60).coerceAtLeast(1)
    return if (m < 60) "$m min" else "${m / 60} h ${(m % 60).toString().padStart(2, '0')}"
}

/**
 * Déplacement dans « Mes chaînes » : la ligne déplacée reste visible (la liste suit d'une
 * ligne quand elle approche d'un bord).
 */
private suspend fun LazyListState.keepVisible(index: Int, delta: Int) {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    if (visible.isEmpty()) return
    val first = visible.first().index
    val last = visible.last().index
    if (index in (first + 2)..(last - 2)) return
    val step = visible.first().size + info.mainAxisItemSpacing
    animateScrollBy(delta * step.toFloat())
}

/** Icône, titre et explication d'une liste vide, selon la catégorie. */
private fun emptyMessage(categoryId: String?): Triple<ImageVector, String, String> = when (categoryId) {
    VirtualCategories.FAVORITES -> Triple(
        AppIcons.Favorites,
        "Mes chaînes est vide",
        "Appui long sur OK sur une chaîne pour l'ajouter ici. Gauche : catégories.",
    )
    VirtualCategories.HISTORY -> Triple(
        AppIcons.History,
        "Aucune chaîne regardée",
        "Les chaînes regardées plus de quelques secondes apparaîtront ici. Gauche : catégories.",
    )
    else -> Triple(AppIcons.Live, "Aucune chaîne dans cette catégorie", "Gauche : catégories.")
}

/**
 * Fondu des bords de la grille : les lignes s'effacent en haut et en bas au lieu d'être
 * coupées net (seulement du côté où la liste peut encore défiler). Un seul calque pour la
 * liste, masqué par deux dégradés ; rien en effets réduits.
 */
private fun Modifier.fadingEdges(list: LazyListState, enabled: Boolean, top: Dp = 20.dp, bottom: Dp = 36.dp): Modifier =
    if (!enabled) {
        this
    } else {
        this
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val t = if (list.canScrollBackward) top.toPx() else 0f
                val b = if (list.canScrollForward) bottom.toPx() else 0f
                if (t > 0f) {
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = t),
                        size = Size(size.width, t),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (b > 0f) {
                    val y = size.height - b
                    drawRect(
                        Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = y, endY = size.height),
                        topLeft = Offset(0f, y),
                        size = Size(size.width, b),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
    }

/** Liste vide : rien à focaliser, mais gauche doit quand même ouvrir les catégories. */
@Composable
private fun EmptyList(icon: ImageVector, title: String, text: String, onOk: () -> Unit, openCategories: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(
        Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.DirectionLeft -> {
                        openCategories()
                        true
                    }
                    e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter -> {
                        onOk()
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .padding(top = 32.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val p = Glass.palette
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(p.accent.color.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = p.accent.color, modifier = Modifier.size(30.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = p.content)
            Text(text, style = MaterialTheme.typography.bodyLarge, color = p.contentMuted)
        }
    }
}

/**
 * Menu et catégories, cachés à gauche de l'écran et révélés par le glissement du guide.
 * Parcourir les catégories met à jour la grille après un court arrêt ; OK la sélectionne et
 * revient à la grille. Gauche dans les catégories : le menu.
 */
@Composable
private fun SidePanels(
    state: PlayerUiState,
    panel: Int,
    setPanel: (Int) -> Unit,
    actions: GuideActions,
    notify: (String) -> Unit,
    modifier: Modifier,
) {
    val p = Glass.palette
    val categoryFocus = remember { FocusRequester() }
    val menuFocus = remember { FocusRequester() }
    val categories = state.categories
    val selectedIndex = remember(categories, state.categoryId) {
        categories.indexOfFirst { it.id == state.categoryId }.coerceAtLeast(0)
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 3).coerceAtLeast(0))
    var browsed by remember { mutableStateOf<CategoryItem?>(null) }
    LaunchedEffect(browsed) {
        val c = browsed ?: return@LaunchedEffect
        delay(CATEGORY_SETTLE_MS)
        if (c.id != state.categoryId) actions.selectCategory(c.id)
    }
    LaunchedEffect(panel) {
        val target = when (panel) {
            GuidePanel.CATEGORIES -> categoryFocus
            GuidePanel.MENU -> menuFocus
            else -> return@LaunchedEffect
        }
        if (panel == GuidePanel.CATEGORIES && selectedIndex !in list.layoutInfo.visibleItemsInfo.map { it.index }) {
            list.scrollToItem((selectedIndex - 3).coerceAtLeast(0))
        }
        repeat(3) {
            withFrameNanos { }
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    fun keys(e: androidx.compose.ui.input.key.KeyEvent, level: Int): Boolean = when (e.key) {
        Key.Back -> {
            if (e.type == KeyEventType.KeyUp) setPanel(level - 1)
            true
        }
        Key.DirectionRight -> {
            if (e.type == KeyEventType.KeyDown) setPanel(level - 1)
            true
        }
        Key.DirectionLeft -> {
            if (e.type == KeyEventType.KeyDown && level < GuidePanel.MENU) setPanel(level + 1)
            true
        }
        else -> false
    }

    Row(modifier) {
        // Menu : entrées principales, avec libellé.
        Column(
            Modifier
                .width(MENU_WIDTH)
                .fillMaxHeight()
                .padding(start = PANEL_EDGE, end = 12.dp - PANEL_EDGE)
                .onPreviewKeyEvent { keys(it, GuidePanel.MENU) },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Menu", style = MaterialTheme.typography.labelMedium, color = p.contentMuted, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
            val id = state.categoryId
            val fav = id == VirtualCategories.FAVORITES
            val hist = id == VirtualCategories.HISTORY
            // Focus sur l'entrée active, sinon sur « Mes chaînes ».
            MenuItem(AppIcons.Favorites, FAVORITES_NAME, fav, panel == GuidePanel.MENU, Modifier.then(if (!hist) Modifier.focusRequester(menuFocus) else Modifier)) {
                actions.selectCategory(VirtualCategories.FAVORITES)
                setPanel(GuidePanel.NONE)
            }
            MenuItem(AppIcons.History, HISTORY_NAME, hist, panel == GuidePanel.MENU, Modifier.then(if (hist) Modifier.focusRequester(menuFocus) else Modifier)) {
                actions.selectCategory(VirtualCategories.HISTORY)
                setPanel(GuidePanel.NONE)
            }
            MenuItem(AppIcons.Search, "Recherche", false, panel == GuidePanel.MENU, Modifier, actions.openSearch)
        }
        // Catégories.
        Column(
            Modifier
                .width(CATEGORIES_WIDTH)
                .fillMaxHeight()
                .padding(start = PANEL_EDGE, end = 16.dp)
                .onPreviewKeyEvent { keys(it, GuidePanel.CATEGORIES) },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Catégories", style = MaterialTheme.typography.labelMedium, color = p.contentMuted, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
            LazyColumn(
                state = list,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(vertical = 2.dp, horizontal = 2.dp),
                modifier = Modifier.throttleKeyRepeat(),
            ) {
                itemsIndexed(categories, key = { _, c -> c.id ?: "@all" }) { i, c ->
                    val canHide = c.id != null && c.id != VirtualCategories.FAVORITES && c.id != VirtualCategories.HISTORY
                    GlassClickable(
                        onClick = {
                            if (c.id != state.categoryId) actions.selectCategory(c.id)
                            setPanel(GuidePanel.NONE)
                        },
                        // Appui long : masquer la catégorie (ou la réafficher si elle l'est).
                        onLongClick = if (canHide) {
                            {
                                actions.toggleHidden(c)
                                notify(if (c.hidden) "« ${c.name} » réaffichée" else "« ${c.name} » masquée. Appui long pour annuler.")
                            }
                        } else {
                            null
                        },
                        selected = c.id == state.categoryId,
                        focusedScale = 1.02f,
                        focusedGlow = false,
                        quiet = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(GuideTags.CATEGORY)
                            .focusProperties { canFocus = panel == GuidePanel.CATEGORIES }
                            .onFocusChanged { if (it.isFocused) browsed = c }
                            .then(if (i == selectedIndex) Modifier.focusRequester(categoryFocus) else Modifier),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                c.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.Unspecified,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).graphicsLayer { alpha = if (c.hidden) 0.45f else 1f },
                            )
                            if (c.hidden) {
                                Text("masquée", style = MaterialTheme.typography.labelMedium, color = p.contentMuted)
                            } else if (c.count >= 0) {
                                Text(c.count.toString(), style = MaterialTheme.typography.labelMedium, color = p.contentMuted)
                            }
                        }
                    }
                }
                if (state.hiddenCount > 0) {
                    item(key = "@masquees") {
                        GlassClickable(
                            onClick = actions.toggleShowHidden,
                            focusedScale = 1.02f,
                            focusedGlow = false,
                            quiet = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .focusProperties { canFocus = panel == GuidePanel.CATEGORIES },
                        ) {
                            Text(
                                if (state.showHidden) "Cacher les catégories masquées" else "Voir les catégories masquées (${state.hiddenCount})",
                                style = MaterialTheme.typography.labelMedium,
                                color = p.contentMuted,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    GlassClickable(
        onClick = onClick,
        selected = selected,
        focusedScale = 1.02f,
        focusedGlow = false,
        quiet = true,
        modifier = modifier.fillMaxWidth().focusProperties { canFocus = enabled },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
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
        val channel = state.channel
        AnimatedVisibility(
            visible = channel != null && state.buffering && state.error == null,
            enter = fadeIn(tween(TUNING_FADE_MS, delayMillis = TUNING_DELAY_MS)),
            exit = fadeOut(tween(TUNING_FADE_MS)),
        ) {
            if (channel != null) TuningOverlay(channel, compact = true, Modifier.fillMaxSize())
        }
        val message = when {
            channel == null -> "OK sur une chaîne pour l'aperçu"
            state.error != null -> state.error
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
    // Changement de programme : le texte réapparaît en fondu (couche seule, pas de recomposition).
    val fade = remember { Animatable(1f) }
    LaunchedEffect(f?.channel?.key, f?.program) {
        fade.snapTo(DETAILS_FADE_FROM)
        fade.animateTo(1f, tween(DETAILS_FADE_MS))
    }
    Column(
        modifier.padding(top = 2.dp).graphicsLayer { alpha = fade.value },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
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
                    maxLines = 2,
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
                f.channel.number?.toString() ?: if (f.index >= 0) "${f.index + 1}" else "",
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
            val isPlaying = f.index >= 0 && f.index == state.playingIndex
            if (isPlaying) {
                QualityBadges(state.quality ?: remember(f.channel.name) { StreamQuality.fromName(f.channel.name) }, animate = true)
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (isPlaying) "OK : plein écran" else "OK : aperçu",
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
    /** En cours de déplacement (« Mes chaînes ») : cadre d'accent. */
    moving: Boolean = false,
    /** OK sur un programme à venir : sa fiche (sinon OK lance la chaîne). */
    onFutureProgram: ((Program) -> Unit)? = null,
) {
    val accent = Glass.palette.accent.color
    val programs by rememberPrograms(epg, channel, EpgRepository.GRID)
    val windowEnd = windowStart + metrics.windowS
    val visible = remember(programs, windowStart) {
        programs.orEmpty().filter { it.end > windowStart && it.start < windowEnd && it.end > it.start }
    }
    var hasFocus by remember { mutableStateOf(false) }
    // Halo de la ligne focalisée : apparaît en fondu, lu au dessin seulement.
    val glow by animateFloatAsState(if (hasFocus) 1f else 0f, tween(ROW_GLOW_MS), label = "halo")
    var selected by remember { mutableIntStateOf(0) }
    // OK : on ne réagit au relâchement que si l'appui a commencé ici (l'OK qui ouvre le guide
    // depuis le plein écran ne doit pas lancer la chaîne focalisée à l'arrivée).
    var pressed by remember { mutableStateOf(false) }
    var longPressed by remember { mutableStateOf(false) }
    // Programmes arrivés du serveur après coup : fondu. Depuis le cache, affichés directement.
    val appear = remember { Animatable(if (programs != null) 1f else 0f) }
    LaunchedEffect(programs != null) {
        if (programs != null && appear.value < 1f) appear.animateTo(1f, tween(PROGRAMS_FADE_MS))
    }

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
            .then(if (moving) Modifier.border(2.dp, accent, CELL_SHAPE) else Modifier)
            .clip(CELL_SHAPE)
            .drawBehind {
                val g = glow
                if (g <= 0f) return@drawBehind
                // Lueur d'accent qui part de la gauche, et un trait d'accent sur le bord.
                drawRect(
                    Brush.horizontalGradient(
                        0f to accent.copy(alpha = 0.28f * g),
                        0.4f to accent.copy(alpha = 0.08f * g),
                        1f to Color.White.copy(alpha = 0.05f * g),
                    ),
                )
                drawRect(accent.copy(alpha = g), size = Size(3.dp.toPx(), size.height))
            }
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
                            if (pressed && !longPressed) {
                                val program = visible.getOrNull(selected)
                                if (onFutureProgram != null && program != null && program.start > now) {
                                    onFutureProgram(program)
                                } else {
                                    onClick()
                                }
                            }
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
            ProgramStrip(
                programs = visible,
                windowStart = windowStart,
                windowEnd = windowEnd,
                now = now,
                perSecond = perSecond,
                cursor = if (hasFocus) selected else -1,
                appear = { appear.value },
                modifier = Modifier.fillMaxSize(),
            )
            if (programs != null && visible.isEmpty()) NoGuideCell(hasFocus)
        }
    }
}

/**
 * Étoile des favoris. [pop] : elle vient d'être ajoutée (appui long) et « saute », agrandie
 * puis ramenée par un ressort. Au défilement, elle s'affiche sans animation.
 */
@Composable
private fun FavoriteStar(color: Color, pop: Boolean) {
    val scale = remember { Animatable(if (pop) 0.3f else 1f) }
    LaunchedEffect(Unit) {
        if (scale.value < 1f) scale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow))
    }
    Text(
        "★",
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
    )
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
        // Favori au dernier affichage : l'étoile ne « saute » que si elle vient d'être ajoutée.
        val wasFavorite = remember { BooleanArray(1) { favorite } }
        SideEffect { wasFavorite[0] = favorite }
        val logoScale by animateFloatAsState(if (rowFocused) LOGO_FOCUS_SCALE else 1f, tween(ROW_GLOW_MS), label = "logo")
        Box(Modifier.graphicsLayer { scaleX = logoScale; scaleY = logoScale }) { ChannelLogo(channel, 46.dp, 30.dp) }
        Text(
            channel.name,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (rowFocused || playing) FontWeight.Bold else FontWeight.Normal),
            color = if (rowFocused || playing) accent else p.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (favorite) FavoriteStar(accent, pop = !wasFavorite[0])
        if (playing) Text("▶", style = MaterialTheme.typography.labelMedium, color = accent)
    }
}

/** Case d'un programme, en pixels, avec ses textes déjà mesurés. */
private class CellLayout(
    val x: Float,
    val width: Float,
    val onAir: Boolean,
    val title: TextLayoutResult?,
    val time: TextLayoutResult?,
)

/**
 * Programmes d'une ligne dessinés en une seule passe (cases, titres, heures, ligne
 * « maintenant ») au lieu d'une dizaine de composables par ligne : défilement plus léger.
 * Les textes sont mesurés quand les programmes changent ; déplacer le curseur ne fait que
 * redessiner. Le curseur glisse d'une case à l'autre.
 */
@Composable
private fun ProgramStrip(
    programs: List<Program>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    perSecond: Dp,
    /** Case sous le curseur, -1 si la ligne n'a pas le focus. */
    cursor: Int,
    appear: () -> Float,
    modifier: Modifier,
) {
    val p = Glass.palette
    val accent = p.accent.color
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val titleStyle = MaterialTheme.typography.labelLarge
    val timeStyle = MaterialTheme.typography.labelMedium
    val cells = remember(programs, windowStart, now, perSecond, density, titleStyle, timeStyle) {
        with(density) {
            val px = perSecond.toPx()
            val gap = CELL_GAP.toPx()
            val pad = CELL_PADDING.toPx()
            val spacing = CELL_TEXT_SPACING.toPx()
            programs.map { program ->
                val from = maxOf(program.start, windowStart)
                val to = minOf(program.end, windowEnd)
                val full = px * (to - from)
                val width = (full - gap).coerceAtLeast(4.dp.toPx())
                val time = if (full >= 120.dp.toPx()) {
                    measurer.measure(formatTime(program.start), timeStyle, maxLines = 1, softWrap = false)
                } else {
                    null
                }
                val room = (width - 2 * pad - (time?.let { it.size.width + spacing } ?: 0f)).toInt()
                val title = if (room >= MIN_TITLE_PX) {
                    measurer.measure(
                        program.title,
                        titleStyle,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                        maxLines = 1,
                        constraints = Constraints(maxWidth = room),
                    )
                } else {
                    null
                }
                CellLayout(px * (from - windowStart), width, program.isOnAir(now), title, time)
            }
        }
    }
    val cursorX = remember { Animatable(0f) }
    val cursorWidth = remember { Animatable(0f) }
    val cursorShown = remember { BooleanArray(1) }
    val target = cells.getOrNull(cursor)
    LaunchedEffect(target?.x, target?.width) {
        if (target == null) {
            cursorShown[0] = false
            return@LaunchedEffect
        }
        if (!cursorShown[0]) {
            // Arrivée sur la ligne : le curseur apparaît en place, sans glisser depuis le bord.
            cursorX.snapTo(target.x)
            cursorWidth.snapTo(target.width)
            cursorShown[0] = true
        } else {
            val spec = tween<Float>(CURSOR_GLIDE_MS, easing = FastOutSlowInEasing)
            launch { cursorX.animateTo(target.x, spec) }
            launch { cursorWidth.animateTo(target.width, spec) }
        }
    }
    val idleFill = Color.White.copy(alpha = 0.07f)
    val onAirFill = Color.White.copy(alpha = 0.14f)
    val nowColor = accent.copy(alpha = 0.85f)
    val titleOnAir = p.content
    val titleLater = p.content.copy(alpha = 0.85f)
    val timeColor = p.contentMuted
    val cursorTime = Color.White.copy(alpha = 0.8f)
    Box(
        modifier.drawBehind {
            val h = size.height
            val radius = CornerRadius(CELL_RADIUS.toPx())
            val pad = CELL_PADDING.toPx()
            val spacing = CELL_TEXT_SPACING.toPx()
            // Ligne « maintenant », sous les cases pour ne pas barrer les titres.
            val line = 2.dp.toPx()
            drawRect(nowColor, Offset(perSecond.toPx() * (now - windowStart) - line / 2, 0f), Size(line, h))
            val a = appear()
            if (a <= 0f || cells.isEmpty()) return@drawBehind
            for (c in cells) {
                drawRoundRect(if (c.onAir) onAirFill else idleFill, Offset(c.x, 0f), Size(c.width, h), radius, alpha = a)
            }
            cells.getOrNull(cursor)?.let { c ->
                // Tant que le curseur n'est pas posé (première image après le focus), la case elle-même.
                val x = if (cursorShown[0]) cursorX.value else c.x
                val w = if (cursorShown[0]) cursorWidth.value else c.width
                drawRoundRect(accent, Offset(x, 0f), Size(w, h), radius, alpha = a)
            }
            cells.forEachIndexed { i, c ->
                val onCursor = i == cursor
                var x = c.x + pad
                c.title?.let {
                    val color = if (onCursor) Color.White else if (c.onAir) titleOnAir else titleLater
                    drawText(it, color = color, topLeft = Offset(x, (h - it.size.height) / 2f), alpha = a)
                    x += it.size.width + spacing
                }
                c.time?.let {
                    drawText(it, color = if (onCursor) cursorTime else timeColor, topLeft = Offset(x, (h - it.size.height) / 2f), alpha = a)
                }
            }
        },
    )
}

private val CELL_RADIUS = 6.dp
private val CELL_PADDING = 10.dp
private val CELL_TEXT_SPACING = 8.dp
private const val MIN_TITLE_PX = 12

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

/**
 * Défilement à focus fixe : la ligne focalisée se cale vers le haut de la grille ([FOCUS_PIVOT])
 * et la liste glisse dessous, comme sur les guides des box TV, au lieu d'un focus qui descend
 * jusqu'au bas de l'écran avant que la liste ne bouge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FixedFocusScroll(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides PivotBringIntoViewSpec, content = content)
}

@OptIn(ExperimentalFoundationApi::class)
@Stable
private object PivotBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val leading = FOCUS_PIVOT * containerSize
        // Élément trop grand pour tenir sous le pivot : on l'aligne sur le bas.
        val target = if (size <= containerSize && containerSize - leading < size) containerSize - size else leading
        return offset - target
    }
}

/** Clés des lignes, uniques même si une playlist M3U répète une chaîne. */
internal fun uniqueKeys(channels: List<LiveChannel>): List<String> {
    val seen = HashMap<String, Int>(channels.size * 2)
    return channels.map { c ->
        val n = seen.merge(c.key, 1, Int::plus)!!
        if (n == 1) c.key else "${c.key}#$n"
    }
}
