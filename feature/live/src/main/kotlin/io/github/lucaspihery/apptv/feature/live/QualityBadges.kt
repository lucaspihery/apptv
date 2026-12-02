package io.github.lucaspihery.apptv.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.lucaspihery.apptv.core.data.live.StreamQuality
import io.github.lucaspihery.apptv.core.designsystem.theme.Glass

private val BadgeShape = RoundedCornerShape(5.dp)
private const val BADGE_FADE_MS = 220
/**
 * Pastilles de qualité : définition (4K, QHD, FHD, HD, SD) et images par seconde.
 * Couleurs tirées du thème (accent et blancs translucides), comme le reste de l'interface :
 * 4K en accent plein, haute définition et 50/60 i/s en accent, le reste en blanc discret.
 * Simples aplats (aucune ombre) : peu coûteux, même dans une longue liste.
 */
@Composable
fun QualityBadges(
    quality: StreamQuality?,
    modifier: Modifier = Modifier,
    /** Fondu à l'arrivée (et à chaque nouvelle mesure). Pas dans les listes : rien ne doit clignoter au défilement. */
    animate: Boolean = false,
) {
    if (quality == null) return
    val resolution = quality.resolutionLabel
    val fps = quality.fpsLabel
    if (resolution == null && fps == null) return
    val accent = Glass.palette.accent.color
    val muted = Color.White.copy(alpha = 0.72f)
    val fade = remember(quality) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(quality) { if (fade.value < 1f) fade.animateTo(1f, tween(BADGE_FADE_MS)) }
    Row(modifier.graphicsLayer { alpha = fade.value }, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (resolution != null) {
            when {
                quality.height >= 2000 -> Badge(resolution, Color.White, fill = accent, border = accent)
                quality.height >= 1000 -> Badge(resolution, accent.lighten(), fill = accent.copy(alpha = 0.18f), border = accent.copy(alpha = 0.6f))
                else -> Badge(resolution, muted, fill = Color.White.copy(alpha = 0.08f), border = Color.White.copy(alpha = 0.25f))
            }
        }
        if (fps != null) {
            if ((quality.fps ?: 0) >= 48) {
                Badge(fps, accent.lighten(), fill = accent.copy(alpha = 0.18f), border = accent.copy(alpha = 0.6f))
            } else {
                Badge(fps, muted, fill = Color.White.copy(alpha = 0.08f), border = Color.White.copy(alpha = 0.25f))
            }
        }
    }
}

/** Accent éclairci pour rester lisible en texte sur fond sombre. */
private fun Color.lighten(): Color = Color(
    red = red + (1f - red) * 0.35f,
    green = green + (1f - green) * 0.35f,
    blue = blue + (1f - blue) * 0.35f,
    alpha = alpha,
)

@Composable
private fun Badge(text: String, color: Color, fill: Color, border: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = color,
        maxLines = 1,
        modifier = Modifier
            .background(fill, BadgeShape)
            .border(1.dp, border, BadgeShape)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
