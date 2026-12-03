package io.github.lucaspihery.apptv.feature.live

import kotlin.math.roundToInt
import io.github.lucaspihery.apptv.core.data.live.LiveChannel
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import android.app.Activity
import androidx.core.graphics.drawable.toDrawable
import android.view.SurfaceView
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.ExoPlayer
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/** Plein écran, ou guide avec la vidéo dans le mini lecteur. */
private enum class PlayerMode { FULLSCREEN, GUIDE }

/**
 * Lecture plein écran. La vidéo est dans une `SurfaceView` (résolution native, HDR) ;
 * pendant la lecture, le fond de la fenêtre est vidé et rien d'opaque n'est dessiné
 * sous l'image (piège TCL MediaTek : son sans image). Pas de `GlassBackground` ici.
 *
 * Télécommande en plein écran : haut / bas ou CH+ / CH- pour zapper, OK (ou gauche, menu)
 * pour changer de chaîne dans le guide avec mini lecteur, droite / info pour le bandeau,
 * retour pour revenir à la liste.
 *
 * Guide : la même instance d'ExoPlayer passe dans un mini lecteur (`TextureView`).
 * Une seule sortie vidéo à la fois : seul l'écran courant compose sa vue, qui se branche
 * à la création et se débranche à la libération (voir [FullscreenVideo], [MiniVideo]).
 *
 * Sans chaîne de départ ([PlayerViewModel.autoplay] faux, guide ouvert depuis le menu),
 * on arrive directement sur le guide.
 */
@Composable
fun PlayerRoute(
    onExit: () -> Unit,
    onSearch: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val startedInGuide = !viewModel.autoplay
    var mode by rememberSaveable { mutableStateOf(if (startedInGuide) PlayerMode.GUIDE else PlayerMode.FULLSCREEN) }

    var openCategories by remember { mutableStateOf(false) }
    val activity = LocalContext.current as? Activity
    val fullscreen = mode == PlayerMode.FULLSCREEN
    val watching = state.channel != null
    DisposableEffect(activity, watching) {
        val window = activity?.window
        if (watching) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    // Écran recouvert (recherche, autre appli) : flux coupé, relancé au retour.
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }
    // Fond de fenêtre vidé seulement en plein écran (SurfaceView sous la fenêtre).
    DisposableEffect(activity, fullscreen) {
        val window = activity?.window
        val previous = window?.decorView?.background
        if (fullscreen) window?.setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())
        onDispose { if (fullscreen) window?.setBackgroundDrawable(previous) }
    }

    // Fréquence de l'écran calée sur celle du flux (50 Hz pour les chaînes françaises).
    MatchDisplayRefreshRate(activity, state.frameRate)

    // Le bandeau s'affiche à chaque changement de chaîne ou sur demande, puis disparaît.
    var bannerTick by remember { mutableIntStateOf(0) }
    var bannerVisible by remember { mutableStateOf(false) }
    LaunchedEffect(state.channel, bannerTick, fullscreen) {
        if (!fullscreen) return@LaunchedEffect
        bannerVisible = true
        delay(4_000)
        bannerVisible = false
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(fullscreen) { if (fullscreen) runCatching { focus.requestFocus() } }

    // Position de la grille gardée pendant le plein écran : le guide revient tel qu'on l'a laissé.
    val guideList = rememberLazyListState()

    // Passage guide <-> plein écran : bref fondu depuis le noir, qui masque le changement de
    // sortie vidéo (TextureView <-> SurfaceView). Dessiné au-dessus, rien en dessous de l'image ;
    // à zéro, plus rien n'est dessiné.
    val veil = remember { Animatable(0f) }
    val firstMode = remember { BooleanArray(1) { true } }
    // Mini lecteur -> plein écran : l'image figée de l'aperçu grandit de son cadre jusqu'à
    // l'écran entier, puis s'efface sur la vraie vidéo. Une seule petite image copiée.
    val previewBounds = remember { arrayOfNulls<Rect>(1) }
    val miniView = remember { arrayOfNulls<TextureView>(1) }
    var expandFrom by remember { mutableStateOf<Rect?>(null) }
    var expandFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    val grow = remember { Animatable(1f) }
    LaunchedEffect(fullscreen) {
        if (firstMode[0]) {
            firstMode[0] = false
            return@LaunchedEffect
        }
        try {
            veil.snapTo(1f)
            if (fullscreen && expandFrom != null) {
                grow.snapTo(0f)
                grow.animateTo(1f, tween(EXPAND_MS, easing = FastOutSlowInEasing))
            }
            veil.animateTo(0f, tween(VEIL_MS))
        } finally {
            expandFrom = null
            expandFrame = null
        }
    }

    fun back() {
        when {
            mode == PlayerMode.GUIDE && !startedInGuide && state.channel != null -> mode = PlayerMode.FULLSCREEN
            mode == PlayerMode.FULLSCREEN && startedInGuide -> mode = PlayerMode.GUIDE
            else -> onExit()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            // Après les enfants (onKeyEvent) : le panneau des catégories gère son retour lui-même.
            .onKeyEvent { e ->
                if (e.key == Key.Back) {
                    if (e.type == KeyEventType.KeyUp) back()
                    return@onKeyEvent true
                }
                false
            },
    ) {
        if (fullscreen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .focusRequester(focus)
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionUp, Key.ChannelUp -> { viewModel.next(); true }
                            Key.DirectionDown, Key.ChannelDown -> { viewModel.previous(); true }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                if (state.error != null) {
                                    viewModel.retry()
                                } else {
                                    openCategories = false
                                    mode = PlayerMode.GUIDE
                                }
                                true
                            }
                            Key.DirectionLeft -> {
                                // Comme les lecteurs IPTV courants : gauche affiche les catégories.
                                openCategories = true
                                mode = PlayerMode.GUIDE
                                true
                            }
                            Key.Menu, Key.Guide -> { openCategories = false; mode = PlayerMode.GUIDE; true }
                            Key.DirectionRight, Key.Info -> { bannerTick++; true }
                            else -> false
                        }
                    }
                    .focusable(),
            ) {
                FullscreenVideo(viewModel.player, state.videoAspect)
                // Zapping : logo et nom de la chaîne (qui pulsent) au lieu d'une image noire ou figée.
                AnimatedVisibility(
                    visible = state.channel != null && state.buffering && state.error == null,
                    enter = fadeIn(tween(TUNING_FADE_MS, delayMillis = TUNING_DELAY_MS)),
                    exit = fadeOut(tween(TUNING_FADE_MS)),
                ) {
                    state.channel?.let { TuningOverlay(it, compact = false, Modifier.fillMaxSize()) }
                }
                AnimatedVisibility(
                    visible = bannerVisible || state.error != null,
                    // Le bandeau monte depuis le bas en apparaissant (dégradé seul, rien de coûteux sur la vidéo).
                    enter = fadeIn(tween(BANNER_MS)) + slideInVertically(tween(BANNER_MS)) { it / 3 },
                    exit = fadeOut(tween(BANNER_MS)) + slideOutVertically(tween(BANNER_MS)) { it / 3 },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    PlayerBanner(state)
                }
            }
        } else {
            GuideScreen(
                state = state,
                epg = viewModel.epg,
                preview = { modifier ->
                    if (state.channel != null) MiniVideo(viewModel.player, state.videoAspect, modifier) { miniView[0] = it } else Box(modifier)
                },
                actions = GuideActions(
                    select = { i ->
                        if (i == state.playingIndex && state.error == null) {
                            expandFrame = miniView[0]?.takeIf { it.isAvailable }?.bitmap?.asImageBitmap()
                            expandFrom = previewBounds[0]
                            mode = PlayerMode.FULLSCREEN
                        } else {
                            viewModel.select(i)
                        }
                    },
                    toggleFavorite = viewModel::toggleFavorite,
                    selectCategory = viewModel::selectCategory,
                    openSearch = onSearch,
                    logout = { viewModel.logout(onLoggedOut) },
                    reload = { viewModel.load(refresh = true) },
                    moveFavorite = viewModel::moveFavorite,
                    toggleHidden = viewModel::toggleHidden,
                    toggleShowHidden = viewModel::toggleShowHidden,
                ),
                panelAtStart = if (openCategories) GuidePanel.CATEGORIES else GuidePanel.NONE,
                list = guideList,
                onPreviewBounds = { previewBounds[0] = it },
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val a = veil.value
                    if (a <= 0f) return@drawBehind
                    drawRect(Color.Black, alpha = a)
                    val from = expandFrom ?: return@drawBehind
                    val frame = expandFrame ?: return@drawBehind
                    val t = grow.value
                    val left = from.left * (1 - t)
                    val top = from.top * (1 - t)
                    val width = from.width + (size.width - from.width) * t
                    val height = from.height + (size.height - from.height) * t
                    drawImage(
                        frame,
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(width.roundToInt(), height.roundToInt()),
                        alpha = a,
                        filterQuality = FilterQuality.Low,
                    )
                },
        )
    }
}

private const val BANNER_MS = 220
private const val VEIL_MS = 200
private const val EXPAND_MS = 260
private const val PULSE_MS = 700

/**
 * Chaîne en cours de chargement : logo et nom au centre, qui pulsent doucement, sur un voile
 * sombre uni (jamais de flou sur la vidéo). La pulsation n'agit que sur la couche (alpha).
 */
@Composable
internal fun TuningOverlay(channel: LiveChannel, compact: Boolean, modifier: Modifier) {
    val pulse by rememberInfiniteTransition(label = "zapping").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulsation",
    )
    Box(modifier.background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.graphicsLayer { alpha = pulse },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 16.dp),
        ) {
            if (compact) ChannelLogo(channel, 72.dp, 44.dp) else ChannelLogo(channel, 176.dp, 104.dp)
            Text(
                channel.name,
                style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.headlineMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Sortie plein écran : `SurfaceView` (résolution native, HDR, changement de fréquence). */
@Composable
private fun FullscreenVideo(player: ExoPlayer, aspect: Float) {
    AndroidView(
        factory = { ctx -> SurfaceView(ctx).also { player.setVideoSurfaceView(it) } },
        // N'efface la sortie que si c'est encore celle-ci (ExoPlayer compare la vue).
        onRelease = { player.clearVideoSurfaceView(it) },
        modifier = Modifier.fillMaxSize().letterbox(aspect).fitVideo(aspect),
    )
}

/** Sortie du mini lecteur : `TextureView`, qui se dessine dans l'interface (coins, superposition). */
@Composable
private fun MiniVideo(player: ExoPlayer, aspect: Float, modifier: Modifier, onView: (TextureView?) -> Unit) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also {
                player.setVideoTextureView(it)
                onView(it)
            }
        },
        onRelease = {
            player.clearVideoTextureView(it)
            onView(null)
        },
        // Le cadre du mini lecteur est déjà noir : pas de bandes à dessiner.
        modifier = modifier.fitVideo(aspect),
    )
}

@Composable
internal fun PlayerBanner(state: PlayerUiState) {
    // Dégradé sombre simple : jamais de flou ni de verre sur la vidéo.
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f)))
            .padding(start = 64.dp, end = 64.dp, top = 64.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            state.channel?.let { ChannelLogo(it, 96.dp, 56.dp) }
            state.channel?.number?.let {
                Text(it.toString(), style = MaterialTheme.typography.headlineMedium, color = Color.White.copy(alpha = 0.7f))
            }
            Text(state.channel?.name.orEmpty(), style = MaterialTheme.typography.headlineMedium, color = Color.White)
            QualityBadges(state.quality, animate = true)
        }
        val now = System.currentTimeMillis() / 1000
        val current = state.programs.firstOrNull { it.end > now }
        val next = state.programs.firstOrNull { current != null && it.start >= current.end }
        if (current != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${formatTime(current.start)} – ${formatTime(current.end)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.7f),
                )
                Text(current.title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1)
            }
            ProgressBar(current.progress(now), Modifier.width(480.dp).height(4.dp))
            if (next != null) {
                Text(
                    "Ensuite ${formatTime(next.start)} · ${next.title}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                )
            }
        }
        val status = when {
            state.error != null -> "${state.error} OK pour réessayer."
            state.buffering -> "Chargement…"
            else -> "Haut / bas pour changer de chaîne"
        }
        Text(
            "$status   ·   ${state.position} / ${state.total}",
            style = MaterialTheme.typography.bodyLarge,
            color = if (state.error != null) Color(0xFFFF8A80) else Color.White.copy(alpha = 0.75f),
        )
    }
}
