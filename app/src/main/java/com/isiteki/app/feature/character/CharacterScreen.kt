package com.isiteki.app.feature.character

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.R
import com.isiteki.app.ui.components.ProgressBar
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.JetBrainsMono
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.twoDigits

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

/** Personaje: silueta (lista para animar en el siguiente bloque) + nivel global y 4 atributos. */
@Composable
fun CharacterScreen(
    modifier: Modifier = Modifier,
    viewModel: CharacterViewModel = viewModel(factory = CharacterFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "Personaje")
        CharacterFigure(Modifier.fillMaxWidth().weight(1f))
        Stats(state)
    }
}

/**
 * Referencia estática invertida con brillo suave. Es el punto de entrada de la animación del
 * próximo bloque: el resto de la pantalla no depende de cómo se dibuje.
 */
@Composable
fun CharacterFigure(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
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

@Composable
private fun Stats(state: CharacterUiState) {
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    Column(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.l)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Column {
                Text(
                    "NIVEL ${twoDigits(state.level)}",
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                    color = IsitekiColors.White,
                )
                SectionLabel(if (state.name.isBlank()) "// OPERADOR" else "// ${state.name.uppercase()}")
                state.lifeWeek?.let { SectionLabel(it) }
            }
            Column(horizontalAlignment = Alignment.End) {
                SectionLabel("HORAS ${state.totalHours.uppercase()}")
                SectionLabel("RACHA ${twoDigits(state.streak)}")
            }
        }
        Spacer(Modifier.height(Spacing.s))
        ProgressBar(state.progress)
        Spacer(Modifier.height(Spacing.xs))
        SectionLabel(state.levelText.uppercase())
        Spacer(Modifier.height(Spacing.l))
        state.attributes.forEach { attr ->
            Row(Modifier.fillMaxWidth().padding(top = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    attr.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = IsitekiColors.Secondary,
                    modifier = Modifier.width(140.dp),
                )
                Text(
                    if (attr.isMastery) "DOMINIO" else "NV ${twoDigits(attr.level)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = IsitekiColors.White,
                    modifier = Modifier.width(72.dp),
                )
                ProgressBar(attr.progress, Modifier.weight(1f), height = 2.dp)
            }
            SectionLabel(attr.progressText)
        }
    }
}
