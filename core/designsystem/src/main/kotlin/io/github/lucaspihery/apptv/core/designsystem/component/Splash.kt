package io.github.lucaspihery.apptv.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.lucaspihery.apptv.core.designsystem.theme.Glass

/** Nom de l'appli, « TV » en couleur d'accent. */
@Composable
fun Wordmark(style: TextStyle, modifier: Modifier = Modifier) {
    val p = Glass.palette
    Text(
        buildAnnotatedString {
            append("App")
            withStyle(SpanStyle(color = p.accent.color)) { append("TV") }
        },
        style = style.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
        color = p.content,
        modifier = modifier,
    )
}

/**
 * Écran de démarrage (lecture du compte, chargement du catalogue) : le nom de l'appli
 * apparaît en fondu en grandissant légèrement, avec une fine barre de chargement dessous.
 * Tout est animé à la couche ou au dessin : aucune recomposition par image.
 */
@Composable
fun Splash(modifier: Modifier = Modifier) {
    val p = Glass.palette
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(SPLASH_ENTER_MS, easing = FastOutSlowInEasing)) }
    val sweep by rememberInfiniteTransition(label = "chargement").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SWEEP_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "balayage",
    )
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.graphicsLayer {
                alpha = enter.value
                val s = 0.94f + 0.06f * enter.value
                scaleX = s
                scaleY = s
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Wordmark(MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp, lineHeight = 52.sp))
            val track = p.content.copy(alpha = 0.12f)
            val accent = p.accent.color
            Box(
                Modifier
                    .width(140.dp)
                    .height(3.dp)
                    .drawBehind {
                        val r = CornerRadius(size.height / 2)
                        drawRoundRect(track, cornerRadius = r)
                        // Segment qui traverse la piste en boucle.
                        val seg = size.width * 0.35f
                        val x = (size.width + seg) * sweep - seg
                        val left = x.coerceAtLeast(0f)
                        val right = (x + seg).coerceAtMost(size.width)
                        if (right > left) drawRoundRect(accent, Offset(left, 0f), Size(right - left, size.height), r)
                    },
            )
        }
    }
}

private const val SPLASH_ENTER_MS = 450
private const val SWEEP_MS = 1_100
