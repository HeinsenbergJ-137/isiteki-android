package com.isiteki.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.isiteki.app.R

/** Títulos y texto: Space Grotesk (Medium / Bold). */
val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

/** Números, XP, rachas y etiquetas de sistema: JetBrains Mono (Regular / Bold). */
val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

private fun grotesk(weight: FontWeight, size: Int, lineHeight: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = SpaceGrotesk,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
)

private fun mono(weight: FontWeight, size: Int, lineHeight: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = JetBrainsMono,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
)

val IsitekiTypography = Typography(
    displayLarge = grotesk(FontWeight.Bold, 56, 60, -1.5),
    displayMedium = grotesk(FontWeight.Bold, 44, 48, -1.0),
    displaySmall = grotesk(FontWeight.Bold, 36, 40, -0.5),
    headlineLarge = grotesk(FontWeight.Bold, 32, 36, -0.5),
    headlineMedium = grotesk(FontWeight.Bold, 28, 32),
    headlineSmall = grotesk(FontWeight.Medium, 24, 28),
    titleLarge = grotesk(FontWeight.Medium, 20, 24),
    titleMedium = grotesk(FontWeight.Medium, 16, 20),
    titleSmall = grotesk(FontWeight.Medium, 14, 20),
    bodyLarge = grotesk(FontWeight.Medium, 16, 24),
    bodyMedium = grotesk(FontWeight.Medium, 14, 20),
    bodySmall = grotesk(FontWeight.Medium, 12, 16),
    labelLarge = mono(FontWeight.Bold, 14, 20, 2.0),
    labelMedium = mono(FontWeight.Normal, 12, 16, 1.0),
    labelSmall = mono(FontWeight.Normal, 10, 12, 1.0),
)

/** Cifras grandes (horas, contadores) en JetBrains Mono, al tamaño de `headlineMedium`. */
val MonoHeadline = mono(FontWeight.Bold, 28, 32)

/** JetBrains Mono a [size] sp, para etiquetas de sistema, horas y cifras. */
@androidx.compose.runtime.Composable
fun monoStyle(size: Int): TextStyle = androidx.compose.material3.MaterialTheme.typography.labelMedium.copy(
    fontFamily = JetBrainsMono,
    fontSize = size.sp,
    lineHeight = (size + 4).sp,
    letterSpacing = 0.5.sp,
)
