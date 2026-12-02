package io.github.lucaspihery.apptv.app

import android.view.Choreographer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Compteur d'images, pour mesurer la fluidité sur la TV elle-même (build avec
 * `-Papptv.frameStats=true`). Chaque seconde : images par seconde et images ratées
 * (intervalle entre deux images plus long que la période de l'écran), puis le total des
 * images ratées depuis le lancement. Le compteur ne se met à jour qu'une fois par seconde.
 */
@Composable
fun FrameStatsOverlay() {
    val view = LocalView.current
    var label by remember { mutableStateOf("") }
    DisposableEffect(view) {
        val refresh = view.display?.refreshRate?.takeIf { it > 1f } ?: 60f
        val periodNs = (1_000_000_000L / refresh).toLong()
        val choreographer = Choreographer.getInstance()
        var last = 0L
        var windowStart = 0L
        var frames = 0
        var dropped = 0
        var totalFrames = 0L
        var totalDropped = 0L
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (last != 0L) {
                    val missed = ((frameTimeNanos - last).toDouble() / periodNs).roundToInt() - 1
                    if (missed > 0) dropped += missed
                    frames++
                } else {
                    windowStart = frameTimeNanos
                }
                last = frameTimeNanos
                if (frameTimeNanos - windowStart >= 1_000_000_000L) {
                    totalFrames += frames + dropped
                    totalDropped += dropped
                    val pct = if (totalFrames > 0) totalDropped * 100.0 / totalFrames else 0.0
                    label = String.format(Locale.FRANCE, "%d i/s · %d ratées · %.1f %% au total", frames, dropped, pct)
                    frames = 0
                    dropped = 0
                    windowStart = frameTimeNanos
                }
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(callback)
        onDispose { choreographer.removeFrameCallback(callback) }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
        if (label.isNotEmpty()) {
            Text(
                label,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
