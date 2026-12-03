package io.github.lucaspihery.apptv.feature.live

import android.app.Activity
import android.os.Build
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.abs
import kotlin.math.roundToInt

/** Mode d'affichage de l'écran, sans dépendre d'Android (testable sur la JVM). */
internal data class DisplayModeInfo(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

/**
 * Mode d'affichage à demander pour une vidéo à [fps] images par seconde, ou `null` s'il n'y a
 * rien à changer : même définition que le mode [current], et une fréquence multiple de la
 * cadence (25 et 50 → 50 Hz, 24 → 24 Hz, 30 et 60 → 60 Hz). Sans cela, une chaîne française
 * à 50 images/s sur un écran à 60 Hz saccade (une image doublée sur cinq).
 */
internal fun pickDisplayMode(modes: List<DisplayModeInfo>, current: DisplayModeInfo, fps: Float): DisplayModeInfo? {
    if (fps.isNaN() || fps < 10f || fps > 130f) return null
    // Écart relatif entre la fréquence et le multiple de la cadence le plus proche.
    fun mismatch(rate: Float): Float {
        val multiple = (rate / fps).roundToInt()
        if (multiple < 1) return Float.MAX_VALUE
        return abs(rate - multiple * fps) / rate
    }
    if (mismatch(current.refreshRate) <= REFRESH_TOLERANCE) return null
    return modes
        .filter { it.width == current.width && it.height == current.height && mismatch(it.refreshRate) <= REFRESH_TOLERANCE }
        // À égalité, la fréquence la plus haute (interface plus fluide par-dessus la vidéo).
        .minWithOrNull(compareBy<DisplayModeInfo> { mismatch(it.refreshRate) }.thenByDescending { it.refreshRate })
}

/** 0,5 % : 23,976 images/s passent sur 24 Hz, 59,94 sur 60 Hz. */
private const val REFRESH_TOLERANCE = 0.005f

/**
 * Cale la fréquence de l'écran sur la cadence du flux ([fps], `null` si inconnue) tant que le
 * lecteur est affiché, puis remet le mode d'origine. Android 11 (TCL) ne change pas seul de
 * fréquence quand le changement n'est pas « sans coupure » : on le demande à la fenêtre.
 */
@Composable
internal fun MatchDisplayRefreshRate(activity: Activity?, fps: Float?) {
    if (activity == null) return
    val window = activity.window ?: return
    val original = remember(window) { window.attributes.preferredDisplayModeId }
    DisposableEffect(window) {
        onDispose {
            window.attributes = window.attributes.apply { preferredDisplayModeId = original }
        }
    }
    LaunchedEffect(window, fps) {
        if (fps == null) return@LaunchedEffect
        val display = activity.displayCompat() ?: return@LaunchedEffect
        val current = display.mode.toInfo()
        val target = pickDisplayMode(display.supportedModes.map { it.toInfo() }, current, fps) ?: return@LaunchedEffect
        window.attributes = window.attributes.apply { preferredDisplayModeId = target.id }
    }
}

private fun Display.Mode.toInfo() = DisplayModeInfo(modeId, physicalWidth, physicalHeight, refreshRate)

private fun Activity.displayCompat(): Display? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        display
    } else {
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay
    }

/**
 * Place la vue vidéo au centre, aux proportions de l'image ([aspect], 0 = inconnues : toute la
 * place), au lieu de l'étirer sur tout l'écran (un flux 4:3 ou 21:9 était déformé).
 * Bandes noires autour, jamais sous l'image : rien d'opaque ne doit recouvrir la `SurfaceView`.
 */
internal fun Modifier.fitVideo(aspect: Float): Modifier = layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = constraints.maxHeight
    val (vw, vh) = fitSize(w, h, aspect)
    val placeable = measurable.measure(Constraints.fixed(vw, vh))
    layout(w, h) { placeable.place((w - vw) / 2, (h - vh) / 2) }
}

/** Bandes noires autour de l'image (à mettre sur le conteneur de [fitVideo]). */
internal fun Modifier.letterbox(aspect: Float): Modifier = drawBehind {
    val (vw, vh) = fitSize(size.width.roundToInt(), size.height.roundToInt(), aspect)
    if (vw >= size.width.roundToInt() && vh >= size.height.roundToInt()) return@drawBehind
    val left = ((size.width.roundToInt() - vw) / 2).toFloat()
    val top = ((size.height.roundToInt() - vh) / 2).toFloat()
    val black = Color.Black
    if (top > 0f) {
        drawRect(black, Offset.Zero, Size(size.width, top))
        drawRect(black, Offset(0f, top + vh), Size(size.width, size.height - top - vh))
    }
    if (left > 0f) {
        drawRect(black, Offset.Zero, Size(left, size.height))
        drawRect(black, Offset(left + vw, 0f), Size(size.width - left - vw, size.height))
    }
}

/** Plus grande taille aux proportions [aspect] qui tient dans [w] × [h]. */
internal fun fitSize(w: Int, h: Int, aspect: Float): Pair<Int, Int> {
    if (aspect <= 0f || aspect.isNaN() || w <= 0 || h <= 0) return w to h
    val byWidth = (w / aspect).roundToInt()
    return if (byWidth <= h) w to byWidth else (h * aspect).roundToInt().coerceAtMost(w) to h
}
