package com.isiteki.app.feature.month

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalDate

internal val CellWidth = 28.dp
internal val CellHeight = 22.dp
internal val GroupGap = 2.dp
private val DayColumnWidth = 40.dp
private val GroupLabelHeight = 16.dp
private val NamesHeight = 24.dp
private val WeeklyHeight = 14.dp

/** Alto de la cabecera de columnas: etiqueta de grupo, número de la leyenda y `2/sem`. */
internal val GridHeaderHeight = GroupLabelHeight + NamesHeight + WeeklyHeight

/**
 * Leyenda numerada de la cuadrícula (D-040): `1  Entrenar`, con el nombre completo; tocarla abre la
 * hoja del hábito. Las columnas llevan solo el número: nada de texto vertical.
 */
@Composable
internal fun GridLegend(groups: List<MonthGroupUi>, onOpenHabit: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.s)) {
        groups.flatMap { it.columns }.forEach { column ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button) { onOpenHabit(column.id) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${column.number}", style = monoStyle(12), color = IsitekiColors.Muted, modifier = Modifier.width(28.dp))
                Text(
                    column.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (column.lead) FontWeight.Bold else null,
                        shadow = if (column.lead) Shadow(IsitekiColors.Glow, blurRadius = 12f) else null,
                    ),
                    color = IsitekiColors.White,
                )
                column.weekly?.let { Text("  $it", style = monoStyle(11), color = IsitekiColors.Muted) }
            }
        }
    }
}

/**
 * Cuadrícula del mes (D-031): columna de días fija a la izquierda y hábitos desplazables en
 * horizontal, alineados fila a fila. Hoy lleva la fila entera con borde. El sueño ya no va aquí
 * (está en MES y en la hoja del día, D-040).
 */
@Composable
internal fun MonthGrid(state: MonthUiState, onOpenDay: (LocalDate) -> Unit, onOpenHabit: (String) -> Unit) {
    val openRow = { index: Int -> state.days.getOrNull(index)?.let { onOpenDay(it.date) } ?: Unit }
    Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.s, vertical = Spacing.m)) {
        Row {
            DayColumn(state.days, openRow)
            Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                if (state.groups.isEmpty()) {
                    Text("// SIN HÁBITOS", style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.padding(Spacing.s))
                } else {
                    Column {
                        GridHeader(state.groups, onOpenHabit)
                        GridBody(state, openRow)
                    }
                }
            }
        }
        state.todayIndex?.let { index ->
            Box(
                Modifier
                    .offset(y = GridHeaderHeight + CellHeight * index)
                    .fillMaxWidth()
                    .height(CellHeight)
                    .border(1.dp, IsitekiColors.Glow),
            )
        }
    }
}

/** `9 X` en mono 12 sp, con la línea de semana tras cada domingo. */
@Composable
private fun DayColumn(days: List<MonthDayUi>, onOpenDay: (Int) -> Unit) {
    Column(Modifier.width(DayColumnWidth)) {
        Spacer(Modifier.height(GridHeaderHeight))
        days.forEachIndexed { index, day ->
            Row(
                Modifier
                    .width(DayColumnWidth)
                    .height(CellHeight)
                    .weekLine(day.endsWeek)
                    .clickable(role = Role.Button) { onOpenDay(index) }
                    .padding(start = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(day.number, style = monoStyle(12), color = if (day.isToday) IsitekiColors.White else IsitekiColors.Secondary)
                Text(" ${day.letter}", style = monoStyle(12), color = IsitekiColors.Muted)
            }
        }
    }
}

/** Línea de 1 dp `Secondary` al pie (después de cada domingo). */
internal fun Modifier.weekLine(show: Boolean): Modifier = if (!show) {
    this
} else {
    drawBehind {
        val y = size.height - 0.5.dp.toPx()
        drawLine(IsitekiColors.Secondary, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }
}

/** Etiqueta de cada grupo, el número de cada columna y `2/sem`; tocar un número abre su hoja. */
@Composable
private fun GridHeader(groups: List<MonthGroupUi>, onOpenHabit: (String) -> Unit) {
    Row(Modifier.height(GridHeaderHeight)) {
        groups.forEachIndexed { index, group ->
            if (index > 0) Box(Modifier.width(GroupGap).height(GridHeaderHeight).background(IsitekiColors.White))
            Column(Modifier.width(CellWidth * group.columns.size)) {
                Text(
                    group.label,
                    style = monoStyle(10).copy(letterSpacing = 0.sp),
                    color = IsitekiColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.height(GroupLabelHeight).padding(start = Spacing.xs),
                )
                Row { group.columns.forEach { ColumnName(it) { onOpenHabit(it.id) } } }
            }
        }
    }
}

@Composable
private fun ColumnName(column: MonthColumnUi, onClick: () -> Unit) {
    Column(
        Modifier
            .width(CellWidth)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (column.lead) "${column.title}, protagonista" else column.title },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(CellWidth, NamesHeight).then(if (column.lead) Modifier.border(1.dp, IsitekiColors.Glow) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${column.number}",
                // El protagonista (D-039) brilla: el único acento es el brillo blanco.
                style = monoStyle(12).copy(
                    letterSpacing = 0.sp,
                    fontWeight = if (column.lead) FontWeight.Bold else null,
                    shadow = if (column.lead) Shadow(IsitekiColors.Glow, blurRadius = 12f) else null,
                ),
                color = IsitekiColors.White,
            )
        }
        Box(Modifier.height(WeeklyHeight), contentAlignment = Alignment.Center) {
            column.weekly?.let { Text(it, style = monoStyle(8).copy(letterSpacing = 0.sp), color = IsitekiColors.Muted) }
        }
    }
}

/** Todas las celdas en un solo `Canvas`; tocar una fila abre la hoja de ese día. */
@Composable
private fun GridBody(state: MonthUiState, onOpenDay: (Int) -> Unit) {
    val sizes = state.groups.map { it.columns.size }
    val width = gridWidth(sizes.sum(), sizes.size)
    Canvas(
        Modifier
            .size(width, CellHeight * state.days.size)
            .pointerInput(state.days.size) {
                detectTapGestures { onOpenDay((it.y / CellHeight.toPx()).toInt().coerceIn(0, state.days.lastIndex)) }
            },
    ) {
        drawGrid(state.days, sizes)
    }
}

/** Ancho total de [columns] columnas con sus separaciones de grupo. */
internal fun gridWidth(columns: Int, groups: Int): Dp = CellWidth * columns + GroupGap * (groups - 1).coerceAtLeast(0)
