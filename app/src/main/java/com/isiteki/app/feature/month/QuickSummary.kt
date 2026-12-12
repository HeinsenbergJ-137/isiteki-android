package com.isiteki.app.feature.month

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.WEEK_COUNTS_PERCENT
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/**
 * Resumen simple (D-040): tres cifras en mono separadas por líneas de 1 dp, cada una con su etiqueta
 * gris debajo. La primera lleva el brillo. Nada más: sin gráficos ni frases.
 */
@Composable
internal fun QuickSummary(cells: List<SummaryCellUi>) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = SideMargin, vertical = Spacing.m),
    ) {
        cells.forEachIndexed { i, cell ->
            if (i > 0) Box(Modifier.width(BorderWidth).fillMaxHeight().background(IsitekiColors.Line))
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = Spacing.s)
                    .clearAndSetSemantics { contentDescription = "${cell.value} ${cell.label}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    cell.value,
                    style = monoStyle(20).copy(shadow = if (i == 0) Shadow(IsitekiColors.Glow, blurRadius = 16f) else null),
                    color = IsitekiColors.White,
                    maxLines = 1,
                )
                // «RACHA · ESCUDO ■» no cabe en una línea: cada parte va en la suya.
                cell.label.split(" · ").forEach { Text(it, style = monoStyle(10), color = IsitekiColors.Muted, maxLines = 1) }
            }
        }
    }
}

/**
 * Línea del sistema: mono entre corchetes con borde blanco y brillo. Con [progress], la barra de la
 * semana debajo con la raya del 70 %.
 */
@Composable
internal fun SystemLine(text: String, progress: Float? = null) {
    Column(
        Modifier
            .padding(horizontal = SideMargin, vertical = Spacing.s)
            .fillMaxWidth()
            .border(BorderWidth, IsitekiColors.Glow)
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text("[$text]", style = monoStyle(12), color = IsitekiColors.White)
        if (progress != null) GoalBar(progress)
    }
}

/** Barra de 0 a 1 con la raya del 70 % (la regla de la semana, D-015). */
@Composable
internal fun GoalBar(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .drawBehind {
                drawRect(IsitekiColors.Line)
                drawRect(IsitekiColors.White, size = Size(size.width * progress.coerceIn(0f, 1f), size.height))
                val x = size.width * WEEK_COUNTS_PERCENT / 100f
                drawLine(IsitekiColors.Secondary, Offset(x, -2.dp.toPx()), Offset(x, size.height + 2.dp.toPx()), 1.dp.toPx())
            },
    )
}
