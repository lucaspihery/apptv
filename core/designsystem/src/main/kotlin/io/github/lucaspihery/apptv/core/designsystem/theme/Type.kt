package io.github.lucaspihery.apptv.core.designsystem.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Typography

/**
 * Typographie lisible à 3 m sans être envahissante : tailles mesurées (rien sous 12 sp),
 * poids contrastés, interlignage aéré.
 */
val ApptvTypography: Typography = Typography(
    displaySmall = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
).withTabularNumbers()

/**
 * Chiffres de largeur fixe partout (« tnum ») : heures, numéros de chaînes et compteurs
 * restent alignés et ne bougent pas quand l'heure change.
 */
private fun Typography.withTabularNumbers(): Typography {
    fun TextStyle.tnum() = copy(fontFeatureSettings = "tnum")
    return copy(
        displayLarge = displayLarge.tnum(),
        displayMedium = displayMedium.tnum(),
        displaySmall = displaySmall.tnum(),
        headlineLarge = headlineLarge.tnum(),
        headlineMedium = headlineMedium.tnum(),
        headlineSmall = headlineSmall.tnum(),
        titleLarge = titleLarge.tnum(),
        titleMedium = titleMedium.tnum(),
        titleSmall = titleSmall.tnum(),
        bodyLarge = bodyLarge.tnum(),
        bodyMedium = bodyMedium.tnum(),
        bodySmall = bodySmall.tnum(),
        labelLarge = labelLarge.tnum(),
        labelMedium = labelMedium.tnum(),
        labelSmall = labelSmall.tnum(),
    )
}
