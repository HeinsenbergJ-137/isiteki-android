package com.isiteki.app.feature.month

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

private val SleepWidth = 112.dp
private val SleepPad = 8.dp
private val AxisHeight = 16.dp
private const val SLEEP_MIN = 4f
private const val SLEEP_MAX = 10f

/** X de [hours] en una columna de [width] px: de 4 a 10 h; fuera de rango, pegado al borde. */
private fun DrawScope.sleepX(hours: Float, width: Float): Float {
    val pad = SleepPad.toPx()
    return pad + (hours.coerceIn(SLEEP_MIN, SLEEP_MAX) - SLEEP_MIN) / (SLEEP_MAX - SLEEP_MIN) * (width - 2 * pad)
}

/**
 * Sueño en vertical a la derecha de la cuadrícula, alineado fila a fila: eje de 4 a 10 h arriba,
 * líneas de puntos verticales, un punto cuadrado de 4 dp por día con dato y los días seguidos unidos.
 */
@Composable
internal fun SleepColumn(sleep: List<Float?>, onOpenDay: (Int) -> Unit) {
    Column(Modifier.width(SleepWidth).padding(start = Spacing.xs)) {
        Box(Modifier.height(GridHeaderHeight).fillMaxWidth()) {
            Text(
                "HORAS DE SUEÑO",
                style = monoStyle(10).copy(letterSpacing = 0.sp),
                color = IsitekiColors.Muted,
                modifier = Modifier.align(Alignment.TopStart).padding(start = Spacing.xs),
            )
            SleepAxis(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(AxisHeight))
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(CellHeight * sleep.size)
                .pointerInput(sleep.size) {
                    detectTapGestures { onOpenDay((it.y / CellHeight.toPx()).toInt().coerceIn(0, sleep.lastIndex)) }
                },
        ) { drawSleep(sleep) }
    }
}

/** `4 5 6 7 8 9 10` en mono 10 sp, cada número sobre su línea. */
@Composable
private fun SleepAxis(modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val style = monoStyle(10).copy(letterSpacing = 0.sp, color = IsitekiColors.Muted)
    Canvas(modifier) {
        (SLEEP_MIN.toInt()..SLEEP_MAX.toInt()).forEach { h ->
            val layout = measurer.measure(h.toString(), style)
            val x = sleepX(h.toFloat(), size.width) - layout.size.width / 2f
            drawText(layout, topLeft = Offset(x.coerceIn(0f, size.width - layout.size.width), 0f))
        }
    }
}

private fun DrawScope.drawSleep(sleep: List<Float?>) {
    val dots = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 3.dp.toPx()))
    (SLEEP_MIN.toInt()..SLEEP_MAX.toInt()).forEach { h ->
        val x = sleepX(h.toFloat(), size.width)
        drawLine(IsitekiColors.Line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx(), pathEffect = dots)
    }
    val rowH = CellHeight.toPx()
    val dot = 4.dp.toPx()
    var previous: Offset? = null
    sleep.forEachIndexed { i, hours ->
        if (hours == null) {
            previous = null // sin dato: la línea se corta
            return@forEachIndexed
        }
        val point = Offset(sleepX(hours, size.width), i * rowH + rowH / 2)
        previous?.let { drawLine(IsitekiColors.White, it, point, 1.5.dp.toPx()) }
        drawRect(IsitekiColors.White, Offset(point.x - dot / 2, point.y - dot / 2), Size(dot, dot))
        previous = point
    }
}
