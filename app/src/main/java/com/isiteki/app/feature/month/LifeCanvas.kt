package com.isiteki.app.feature.month

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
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

/**
 * VIDA: la vida en semanas, el resumen y la línea; sin nacimiento, `PONER FECHA`. Tocar una semana
 * muestra sus fechas marcadas y `MARCAR FECHA` (D-039).
 */
@Composable
internal fun LifeView(life: LifeUi, onSetBirthDate: () -> Unit, actions: LifeMarkActions) {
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
        LifeCanvas(life, actions.onSelectWeek, actions.onSelectCurrent)
        Spacer(Modifier.height(Spacing.l))
        Text(life.summary, style = monoStyle(12), color = IsitekiColors.White)
        Spacer(Modifier.height(Spacing.xs))
        Text(life.line, style = body, color = IsitekiColors.Secondary)
        LifeSelection(life, actions)
        LifeOutsideMarks(life, actions)
    }
    life.editor?.let { LifeMarkEditor(it, actions) }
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
private fun LifeCanvas(life: LifeUi, onSelectWeek: (Int) -> Unit, onSelectCurrent: () -> Unit) {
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
                .semantics {
                    contentDescription = life.summary
                    // Sin tocar coordenadas: elegir la semana actual abre sus marcas y MARCAR FECHA.
                    onClick(label = "Elegir esta semana") {
                        onSelectCurrent()
                        true
                    }
                }
                .pointerInput(life.total, cell) {
                    val geometry = LifeGeometry(AgeLabelWidth.toPx(), cell.toPx(), WeekGap.toPx())
                    detectTapGestures { offset -> geometry.weekAt(offset)?.takeIf { it < life.total }?.let(onSelectWeek) }
                }
                .drawWithCache {
                    val geometry = LifeGeometry(AgeLabelWidth.toPx(), cell.toPx(), WeekGap.toPx())
                    val lived = geometry.path(0 until life.lived)
                    val future = geometry.path((life.current ?: life.lived) + 1 until life.total)
                    // Marcadas (D-039): cuadrado hueco con contorno blanco de 1 dp, sobre vividas y por vivir.
                    val stroke = 1.dp.toPx()
                    val marked = Path().apply { life.marked.forEach { addRect(geometry.rect(it).deflate(stroke / 2)) } }
                    val markedFill = geometry.path(life.marked.filter { it != life.current })
                    val currentMarked = life.current in life.marked
                    val labels = (LABEL_EVERY until rows step LABEL_EVERY).map { it to measurer.measure("$it", labelStyle) }
                    val current = life.current?.let { geometry.rect(it) }
                    val selected = life.selected?.let { geometry.rect(it).inflate(WeekGap.toPx()) }
                    val halo = Halo.toPx()
                    onDrawBehind {
                        drawPath(lived, IsitekiColors.White)
                        drawPath(future, IsitekiColors.Line)
                        drawPath(markedFill, IsitekiColors.Black)
                        drawPath(marked, IsitekiColors.White, style = Stroke(stroke))
                        labels.forEach { (age, text) -> drawText(text, topLeft = Offset(0f, geometry.y(age) - text.size.height / 4f)) }
                        current?.let { drawCurrentWeek(it, halo, pulse.value, if (currentMarked) stroke else null) }
                        selected?.let { drawRect(IsitekiColors.Glow, it.topLeft, it.size, style = Stroke(stroke)) }
                    }
                },
        )
    }
}

/**
 * Semana actual: blanca, con un halo `Glow` de [halo] px cuya opacidad sigue al pulso. Si está
 * marcada ([markStroke]), hueca con su contorno blanco: no se confunde con una sin marcar (Codex 8.2, hallazgo 9).
 */
private fun DrawScope.drawCurrentWeek(week: Rect, halo: Float, pulse: Float, markStroke: Float?) {
    val glow = IsitekiColors.Glow.copy(alpha = IsitekiColors.Glow.alpha * pulse)
    drawRect(glow, week.topLeft - Offset(halo, halo), Size(week.width + 2 * halo, week.height + 2 * halo))
    if (markStroke == null) {
        drawRect(IsitekiColors.White, week.topLeft, week.size)
    } else {
        drawRect(IsitekiColors.Black, week.topLeft, week.size)
        val inner = week.deflate(markStroke / 2)
        drawRect(IsitekiColors.White, inner.topLeft, inner.size, style = Stroke(markStroke))
    }
}

/** Dónde cae cada semana (índice 0) en píxeles: filas de 52 tras la columna de edades. */
private class LifeGeometry(private val left: Float, private val cell: Float, private val gap: Float) {
    fun y(row: Int): Float = row * (cell + gap)

    fun rect(week: Int): Rect = Rect(Offset(left + (week % WEEKS_PER_ROW) * (cell + gap), y(week / WEEKS_PER_ROW)), Size(cell, cell))

    fun path(weeks: Iterable<Int>): Path = Path().apply { weeks.forEach { addRect(rect(it)) } }

    /** Semana (índice 0) bajo [point], o `null` si cae en la columna de edades o fuera de las 52. */
    fun weekAt(point: Offset): Int? {
        if (point.x < left || point.y < 0f) return null
        val column = ((point.x - left) / (cell + gap)).toInt().takeIf { it < WEEKS_PER_ROW } ?: return null
        return (point.y / (cell + gap)).toInt() * WEEKS_PER_ROW + column
    }
}
