package com.isiteki.app.feature.character

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.components.FutureSilhouette
import com.isiteki.app.ui.components.PresentSilhouette
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

// ---- 2.1 Tú hoy frente a tu yo futuro (D-033) ----

private val FigureHeight = 240.dp

/**
 * Dos siluetas lado a lado: TÚ HOY (con partículas según el nivel) y TU YO FUTURO en contorno, rellena
 * hasta el % del camino, con `18 %` / `del camino` entre las dos. Sin ninguna frase del yo futuro, en
 * su lugar `Define tu yo futuro` con `EMPEZAR`.
 */
@Composable
internal fun CharacterFigures(state: CharacterUiState, onDefineFuture: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.l), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            PresentSilhouette(
                level = state.level,
                particles = state.particles,
                halo = state.halo,
                modifier = Modifier.fillMaxWidth().height(FigureHeight).semantics { contentDescription = "Tú hoy" },
            )
            FigureLabel("TÚ HOY · NIVEL ${state.level}")
        }
        val future = state.future
        if (future != null) {
            PathPercent(future, Modifier.height(FigureHeight).padding(horizontal = Spacing.xs))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                FutureSilhouette(
                    fill = future.fill,
                    modifier = Modifier.fillMaxWidth().height(FigureHeight).semantics { contentDescription = "Tu yo futuro" },
                )
                FigureLabel("TU YO FUTURO")
            }
        } else {
            DefineFuture(onDefineFuture, Modifier.weight(1f).height(FigureHeight))
        }
    }
}

@Composable
private fun FigureLabel(text: String) {
    Spacer(Modifier.height(Spacing.s))
    Text(text, style = monoStyle(11), color = IsitekiColors.Secondary, textAlign = TextAlign.Center)
}

/** `18 %` en JetBrains Mono 40 sp y debajo `del camino` en 12 sp `Muted`, centrados. */
@Composable
private fun PathPercent(future: FutureUi, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(future.percent, style = monoStyle(40), color = IsitekiColors.White, maxLines = 1, softWrap = false)
        Text("del camino", style = monoStyle(12), color = IsitekiColors.Muted)
    }
}

/** Sin ninguna frase del yo futuro: `Define tu yo futuro` y `EMPEZAR`, que abre esa sección de Ajustes. */
@Composable
private fun DefineFuture(onDefineFuture: () -> Unit, modifier: Modifier) {
    Box(modifier.padding(start = Spacing.l), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Define tu yo futuro",
                style = MaterialTheme.typography.titleMedium,
                color = IsitekiColors.White,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Spacing.l))
            PrimaryButton("EMPEZAR", onClick = onDefineFuture)
        }
    }
}
