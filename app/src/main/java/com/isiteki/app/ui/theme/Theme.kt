package com.isiteki.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Esquema oscuro fijo: sin color dinámico ni modo claro. */
private val IsitekiColorScheme = darkColorScheme(
    primary = IsitekiColors.White,
    onPrimary = IsitekiColors.Black,
    primaryContainer = IsitekiColors.Surface,
    onPrimaryContainer = IsitekiColors.White,
    inversePrimary = IsitekiColors.Black,
    secondary = IsitekiColors.Secondary,
    onSecondary = IsitekiColors.Black,
    secondaryContainer = IsitekiColors.Surface,
    onSecondaryContainer = IsitekiColors.White,
    tertiary = IsitekiColors.Secondary,
    onTertiary = IsitekiColors.Black,
    tertiaryContainer = IsitekiColors.Surface,
    onTertiaryContainer = IsitekiColors.White,
    background = IsitekiColors.Black,
    onBackground = IsitekiColors.White,
    surface = IsitekiColors.Black,
    onSurface = IsitekiColors.White,
    surfaceVariant = IsitekiColors.Surface,
    onSurfaceVariant = IsitekiColors.Secondary,
    surfaceTint = IsitekiColors.Black,
    inverseSurface = IsitekiColors.White,
    inverseOnSurface = IsitekiColors.Black,
    error = IsitekiColors.White,
    onError = IsitekiColors.Black,
    errorContainer = IsitekiColors.Surface,
    onErrorContainer = IsitekiColors.White,
    outline = IsitekiColors.Line,
    outlineVariant = IsitekiColors.Line,
    scrim = IsitekiColors.Black,
    surfaceBright = IsitekiColors.Surface,
    surfaceDim = IsitekiColors.Black,
    surfaceContainerLowest = IsitekiColors.Black,
    surfaceContainerLow = IsitekiColors.Surface,
    surfaceContainer = IsitekiColors.Surface,
    surfaceContainerHigh = IsitekiColors.Surface,
    surfaceContainerHighest = IsitekiColors.Surface,
)

/** Formas rectas: radio entre 0 y 2 dp. */
private val IsitekiShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(2.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
)

/** Espaciado en múltiplos de 4 dp. */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

/** Grosor estándar de bordes y separadores. */
val BorderWidth = 1.dp

@Composable
fun IsitekiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IsitekiColorScheme,
        typography = IsitekiTypography,
        shapes = IsitekiShapes,
        content = content,
    )
}
