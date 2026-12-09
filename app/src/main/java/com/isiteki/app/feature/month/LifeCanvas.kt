package com.isiteki.app.feature.month

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.rememberReduceMotion
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

private const val WEEKS_PER_ROW = 52
private const val LABEL_EVERY = 10
private const val PULSE_HALF_MS = 800
private val WeekGap = 1.5.dp
private val AgeLabelWidth = 20.dp
private val Halo = 2.dp

/** VIDA: la vida en semanas, el resumen y la línea; sin nacimiento, `PONER FECHA`. */
@Composable
internal fun LifeView(life: LifeUi, onSetBirthDate: () -> Unit) {
    val body = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = SideMargin, vertical = Spacing.xl),
    ) {
        if (!life.hasBirth) {
            Text("Pon tu fecha de nacimiento para ver tu vida en semanas.", style = body, color = IsitekiColors.Secondary)
            Spacer(Modifier.height(Spacing.xl))
            PrimaryButton("PONER FECHA", onClick = onSetBirthDate)
            return@Column
        }
        LifeCanvas(life)
        Spacer(Modifier.height(Spacing.l))
        Text(life.summary, style = monoStyle(12), color = IsitekiColors.White)
        Spacer(Modifier.height(Spacing.xs))
        Text(life.line, style = body, color = IsitekiColors.Secondary)
    }
}

/** Pulso de 1,6 s (ida y vuelta) del halo de la semana actual; fijo con «Quitar animaciones». */
@Composable
private fun rememberPulse(): State<Float> {
    if (rememberReduceMotion()) return remember { mutableFloatStateOf(1f) }
    return rememberInfiniteTransition(label = "vida").animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_HALF_MS, easing = LinearEasing), RepeatMode.Reverse),
        label = "halo",
    )
}

/**
 * 52 columnas × horizonte en filas, en **un solo** dibujo: las semanas vividas y las por vivir se
 * guardan como dos `Path` en caché (se rehacen solo si cambia el tamaño o los datos) y cada fotograma
 * del pulso solo repinta esos dos trazos y el halo. Sin un composable por semana.
 */
@Composable
private fun LifeCanvas(life: LifeUi) {
    val rows = (life.total + WEEKS_PER_ROW - 1) / WEEKS_PER_ROW
    val pulse = rememberPulse()
    val measurer = rememberTextMeasurer()
    val labelStyle = monoStyle(10).copy(letterSpacing = 0.sp, color = IsitekiColors.Muted)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = (maxWidth - AgeLabelWidth - WeekGap * (WEEKS_PER_ROW - 1)) / WEEKS_PER_ROW
        val height = (cell + WeekGap) * rows
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics { contentDescription = life.summary }
                .drawWithCache {
                    val geometry = LifeGeometry(AgeLabelWidth.toPx(), cell.toPx(), WeekGap.toPx())
                    val lived = geometry.path(0 until life.lived)
                    val future = geometry.path((life.current ?: life.lived) + 1 until life.total)
                    val labels = (LABEL_EVERY until rows step LABEL_EVERY).map { it to measurer.measure("$it", labelStyle) }
                    val current = life.current?.let { geometry.rect(it) }
                    val halo = Halo.toPx()
                    onDrawBehind {
                        drawPath(lived, IsitekiColors.White)
                        drawPath(future, IsitekiColors.Line)
                        labels.forEach { (age, text) -> drawText(text, topLeft = Offset(0f, geometry.y(age) - text.size.height / 4f)) }
                        current?.let { drawCurrentWeek(it, halo, pulse.value) }
                    }
                },
        )
    }
}

/** Semana actual: blanca, con un halo `Glow` de [halo] px cuya opacidad sigue al pulso. */
private fun DrawScope.drawCurrentWeek(week: Rect, halo: Float, pulse: Float) {
    val glow = IsitekiColors.Glow.copy(alpha = IsitekiColors.Glow.alpha * pulse)
    drawRect(glow, week.topLeft - Offset(halo, halo), Size(week.width + 2 * halo, week.height + 2 * halo))
    drawRect(IsitekiColors.White, week.topLeft, week.size)
}

/** Dónde cae cada semana (índice 0) en píxeles: filas de 52 tras la columna de edades. */
private class LifeGeometry(private val left: Float, private val cell: Float, private val gap: Float) {
    fun y(row: Int): Float = row * (cell + gap)

    fun rect(week: Int): Rect = Rect(Offset(left + (week % WEEKS_PER_ROW) * (cell + gap), y(week / WEEKS_PER_ROW)), Size(cell, cell))

    fun path(weeks: IntRange): Path = Path().apply { weeks.forEach { addRect(rect(it)) } }
}
