package com.isiteki.app.feature.month

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.MonthCell
import com.isiteki.app.ui.theme.IsitekiColors

private val HatchStep = 5.dp
private val DashWidth = 8.dp

/**
 * Dibuja las celdas de [days] (una por columna, en el orden de los grupos de tamaños [groupSizes]),
 * los separadores de 2 dp entre grupos y la línea de semana tras cada domingo.
 */
internal fun DrawScope.drawGrid(days: List<MonthDayUi>, groupSizes: List<Int>) {
    val cellW = CellWidth.toPx()
    val cellH = CellHeight.toPx()
    val gap = GroupGap.toPx()
    // X de cada columna: los grupos se separan con una banda blanca de 2 dp.
    val xs = buildList {
        var x = 0f
        groupSizes.forEachIndexed { g, n ->
            if (g > 0) x += gap
            repeat(n) {
                add(x)
                x += cellW
            }
        }
    }
    days.forEachIndexed { row, day ->
        val y = row * cellH
        day.cells.forEachIndexed { col, cell -> drawCell(cell, Offset(xs[col], y), Size(cellW, cellH)) }
    }
    var x = 0f
    groupSizes.dropLast(1).forEach { n ->
        x += n * cellW
        drawRect(IsitekiColors.White, Offset(x, 0f), Size(gap, size.height))
        x += gap
    }
    days.forEachIndexed { row, day ->
        if (day.endsWeek) {
            val y = (row + 1) * cellH - 0.5.dp.toPx()
            drawLine(IsitekiColors.Secondary, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
    }
}

/**
 * Una celda de 28 × 22 dp (especificación de la Fase 6 §2.1.5): cumplido relleno blanco; no tocaba
 * rayado gris; quitado `—`; fallado y semanal disponible vacíos; abierto con borde `Secondary`;
 * futuro con borde `Line` al 50 %.
 */
private fun DrawScope.drawCell(cell: MonthCell, topLeft: Offset, size: Size) {
    val stroke = 1.dp.toPx()
    when (cell) {
        MonthCell.DONE -> drawRect(IsitekiColors.White, topLeft, size)
        MonthCell.NOT_DUE -> drawHatch(topLeft, size)
        MonthCell.SKIPPED -> {
            val dash = DashWidth.toPx()
            val mid = Offset(topLeft.x + size.width / 2, topLeft.y + size.height / 2)
            drawLine(IsitekiColors.Muted, Offset(mid.x - dash / 2, mid.y), Offset(mid.x + dash / 2, mid.y), 1.5.dp.toPx())
        }
        MonthCell.MISSED, MonthCell.AVAILABLE, MonthCell.PENDING, MonthCell.FUTURE -> Unit
    }
    val border: Color = when (cell) {
        MonthCell.PENDING -> IsitekiColors.Secondary
        MonthCell.FUTURE -> IsitekiColors.Line.copy(alpha = 0.5f)
        else -> IsitekiColors.Line
    }
    drawRect(
        border,
        Offset(topLeft.x + stroke / 2, topLeft.y + stroke / 2),
        Size(size.width - stroke, size.height - stroke),
        style = Stroke(stroke),
    )
}

/** Relleno `Surface` con rayado fino `Line` en diagonal: el gris del cuaderno. */
private fun DrawScope.drawHatch(topLeft: Offset, size: Size) {
    drawRect(IsitekiColors.Surface, topLeft, size)
    val step = HatchStep.toPx()
    clipRect(topLeft.x, topLeft.y, topLeft.x + size.width, topLeft.y + size.height) {
        var d = -size.height
        while (d < size.width) {
            drawLine(
                IsitekiColors.Line,
                Offset(topLeft.x + d, topLeft.y + size.height),
                Offset(topLeft.x + d + size.height, topLeft.y),
                1.dp.toPx(),
            )
            d += step
        }
    }
}
