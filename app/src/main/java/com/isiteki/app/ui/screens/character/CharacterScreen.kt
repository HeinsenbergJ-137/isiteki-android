package com.isiteki.app.ui.screens.character

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.isiteki.app.R
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

/** Invierte los colores: la referencia (negro sobre blanco) se ve blanca sobre negro. */
private val InvertColors = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** Fase 1: referencia estática invertida con brillo suave. El personaje animado llega en la Fase 2. */
@Composable
fun CharacterScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "Personaje")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                // Capa propia para que el brillo (Screen) se mezcle solo con el personaje.
                // El degradado ocupa toda el área y se desvanece antes de los bordes: sin cortes rectos.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(IsitekiColors.Glow.copy(alpha = 0.18f), Color.Transparent),
                            center = center,
                            radius = size.minDimension / 2f,
                        ),
                        blendMode = BlendMode.Screen,
                    )
                }
                .padding(Spacing.xl),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.fillMaxHeight(0.9f),
                contentAlignment = Alignment.Center,
            ) {
                // Halo: copia desenfocada detrás (Android 12+; en versiones anteriores se ignora).
                Image(
                    painter = painterResource(R.drawable.referencia_personaje),
                    contentDescription = null,
                    colorFilter = InvertColors,
                    contentScale = ContentScale.Fit,
                    alpha = 0.7f,
                    modifier = Modifier.blur(16.dp, BlurredEdgeTreatment.Unbounded),
                )
                Image(
                    painter = painterResource(R.drawable.referencia_personaje),
                    contentDescription = "Personaje",
                    colorFilter = InvertColors,
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}
