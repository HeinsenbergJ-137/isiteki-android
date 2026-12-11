package com.isiteki.app.feature.month

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import com.isiteki.app.ui.formatDayOfMonth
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
private val GridHeaderHeight = GroupLabelHeight + NamesHeight + WeeklyHeight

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
 * Cabecera fija de la cuadrícula (D-040): va en un `stickyHeader` de la lista, así que los números de
 * las columnas siguen a la vista al desplazarse hasta hoy. Comparte [scroll] con el cuerpo, para que
 * cabecera y columnas se muevan juntas en horizontal.
 */
@Composable
internal fun MonthGridHeader(state: MonthUiState, scroll: ScrollState, onOpenHabit: (String) -> Unit) {
    if (state.groups.isEmpty()) return
    Row(Modifier.fillMaxWidth().background(IsitekiColors.Black).padding(start = Spacing.s, end = Spacing.s, top = Spacing.m)) {
        Spacer(Modifier.width(DayColumnWidth))
        Box(Modifier.weight(1f).horizontalScroll(scroll)) { GridHeader(state.groups, onOpenHabit) }
    }
}

/**
 * Cuerpo de la cuadrícula del mes (D-031): columna de días fija a la izquierda y hábitos desplazables
 * en horizontal con [scroll], alineados fila a fila. Hoy lleva la fila entera con borde. El sueño ya
 * no va aquí (está en MES y en la hoja del día, D-040).
 */
@Composable
internal fun MonthGrid(state: MonthUiState, scroll: ScrollState, onOpenDay: (LocalDate) -> Unit) {
    val openRow = { index: Int -> state.days.getOrNull(index)?.let { onOpenDay(it.date) } ?: Unit }
    Box(Modifier.fillMaxWidth().padding(start = Spacing.s, end = Spacing.s, bottom = Spacing.m)) {
        if (state.groups.isEmpty()) {
            Text("// SIN HÁBITOS", style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.padding(Spacing.s))
            return@Box
        }
        Row {
            DayColumn(state.days, openRow)
            Box(Modifier.weight(1f).horizontalScroll(scroll)) { GridBody(state, openRow) }
        }
        state.todayIndex?.let { index ->
            Box(
                Modifier
                    .offset(y = CellHeight * index)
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
        days.forEachIndexed { index, day ->
            Row(
                Modifier
                    .width(DayColumnWidth)
                    .height(CellHeight)
                    .weekLine(day.endsWeek)
                    .clickable(role = Role.Button) { onOpenDay(index) }
                    .semantics { contentDescription = formatDayOfMonth(day.date) }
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
    val currentOpen by rememberUpdatedState(onOpenDay)
    val currentLast by rememberUpdatedState(state.days.lastIndex)
    Canvas(
        Modifier
            .size(width, CellHeight * state.days.size)
            // El detector vive mientras no cambie la clave: con el mes en ella y el callback al día, un
            // toque nunca abre un día de otro mes (enero y diciembre tienen los mismos 31 días).
            .pointerInput(state.month) {
                detectTapGestures { tap -> currentOpen((tap.y / CellHeight.toPx()).toInt().coerceIn(0, currentLast)) }
            },
    ) {
        drawGrid(state.days, sizes)
    }
}

/** Ancho total de [columns] columnas con sus separaciones de grupo. */
internal fun gridWidth(columns: Int, groups: Int): Dp = CellWidth * columns + GroupGap * (groups - 1).coerceAtLeast(0)
