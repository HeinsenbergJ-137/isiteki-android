package com.isiteki.app.feature.month

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.rules.CellState
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.twoDigits

private val Cell = 20.dp
private val LabelWidth = 120.dp
private val SleepChartHeight = 72.dp
private const val SLEEP_SCALE_MAX = 12f

@Composable
fun MonthScreen(
    modifier: Modifier = Modifier,
    viewModel: MonthViewModel = viewModel(factory = MonthFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MonthContent(state, viewModel::previousMonth, viewModel::nextMonth, viewModel::selectDay, modifier)
}

@Composable
private fun MonthContent(
    state: MonthUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelectDay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "Mes")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            MonthSelector(state.title, state.canGoNext, onPrevious, onNext)
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
            if (!state.loading && state.rows.isEmpty()) {
                SectionLabel("// SIN HÁBITOS ESTE MES", Modifier.padding(Spacing.xl))
            } else {
                Grid(state, onSelectDay)
                Legend()
            }
        }
        state.selected?.let { HudFooter(it) }
    }
}

@Composable
private fun MonthSelector(title: String, canGoNext: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl, vertical = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "‹",
            style = MaterialTheme.typography.headlineSmall,
            color = IsitekiColors.White,
            modifier = Modifier.clickable(role = Role.Button, onClick = onPrevious).padding(horizontal = Spacing.m),
        )
        Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = IsitekiColors.White)
        Text(
            "›",
            style = MaterialTheme.typography.headlineSmall,
            color = if (canGoNext) IsitekiColors.White else IsitekiColors.Line,
            modifier = Modifier.clickable(enabled = canGoNext, role = Role.Button, onClick = onNext).padding(horizontal = Spacing.m),
        )
    }
}

/**
 * Columna fija de etiquetas + zona desplazable con los días. La cuadrícula y el gráfico de
 * sueño están dentro del MISMO contenedor desplazable: comparten el eje X columna a columna.
 */
@Composable
private fun Grid(state: MonthUiState, onSelectDay: (Int) -> Unit) {
    val scroll = rememberScrollState()
    val cellPx = with(LocalDensity.current) { Cell.toPx() }
    // Al abrir, el día de hoy queda a la vista.
    LaunchedEffect(state.todayIndex, cellPx) {
        state.todayIndex?.let { scroll.scrollTo(((it - 6) * cellPx).toInt().coerceAtLeast(0)) }
    }
    val selectedIndex = state.selected?.dayIndex

    Row(Modifier.padding(start = Spacing.l, top = Spacing.m)) {
        // Etiquetas fijas.
        Column(Modifier.width(LabelWidth)) {
            Box(Modifier.height(Cell))
            state.rows.forEach { row ->
                Row(Modifier.height(Cell), verticalAlignment = Alignment.CenterVertically) {
                    HabitTypeGlyph(row.type, size = 8.dp, color = if (row.archived) IsitekiColors.Muted else IsitekiColors.White)
                    Spacer(Modifier.width(Spacing.xs))
                    Text(
                        row.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (row.archived) IsitekiColors.Muted else IsitekiColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(row.percentLabel, style = MaterialTheme.typography.labelSmall, color = IsitekiColors.White)
                    Spacer(Modifier.width(Spacing.xs))
                }
            }
            Spacer(Modifier.height(Spacing.m))
            Column(Modifier.height(SleepChartHeight), verticalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("SUEÑO ${SLEEP_SCALE_MAX.toInt()}H")
                SectionLabel("0H")
            }
        }

        // Días: desplazamiento horizontal compartido.
        Column(
            Modifier
                .horizontalScroll(scroll)
                .pointerInput(state.days.size) {
                    detectTapGestures { offset -> onSelectDay((offset.x / cellPx).toInt()) }
                }
                .padding(end = Spacing.l),
        ) {
            Row {
                state.days.forEachIndexed { index, day ->
                    val isSelected = index == selectedIndex
                    Box(
                        Modifier
                            .size(Cell)
                            .background(if (isSelected) IsitekiColors.White else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            twoDigits(day),
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
                            color = when {
                                isSelected -> IsitekiColors.Black
                                index == state.todayIndex -> IsitekiColors.White
                                else -> IsitekiColors.Muted
                            },
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            state.rows.forEach { row ->
                Canvas(Modifier.width(Cell * state.days.size).height(Cell)) {
                    row.cells.forEachIndexed { i, cell -> drawCell(cell, Offset(i * size.height, 0f), size.height) }
                    selectedIndex?.let { drawSelection(it) }
                }
            }
            Spacer(Modifier.height(Spacing.m))
            SleepChart(state.sleep, selectedIndex, Modifier.width(Cell * state.days.size).height(SleepChartHeight))
        }
    }
}

/** Formas B/N: ■ cumplido · ⊠ fallado · □ sin registro · ▪ no programado · (vacío) futuro. */
private fun DrawScope.drawCell(state: CellState, topLeft: Offset, cell: Float) {
    val inset = cell * 0.2f
    val box = cell - inset * 2
    val origin = Offset(topLeft.x + inset, topLeft.y + inset)
    val stroke = 1.dp.toPx()
    when (state) {
        CellState.DONE -> drawRect(IsitekiColors.White, origin, Size(box, box))
        CellState.MISSED -> {
            drawRect(IsitekiColors.Secondary, origin, Size(box, box), style = Stroke(stroke))
            drawLine(IsitekiColors.Secondary, origin, Offset(origin.x + box, origin.y + box), stroke)
            drawLine(IsitekiColors.Secondary, Offset(origin.x + box, origin.y), Offset(origin.x, origin.y + box), stroke)
        }
        CellState.PENDING -> drawRect(IsitekiColors.Secondary, origin, Size(box, box), style = Stroke(stroke))
        CellState.NOT_SCHEDULED -> {
            // Punto cuadrado de 2 dp centrado: formas rectas, nada de círculos (AGENTS.md).
            val dot = 2.dp.toPx()
            drawRect(
                IsitekiColors.Muted,
                Offset(topLeft.x + (cell - dot) / 2, topLeft.y + (cell - dot) / 2),
                Size(dot, dot),
            )
        }
        CellState.FUTURE -> Unit
    }
}

private fun DrawScope.drawSelection(index: Int) {
    val cell = size.height
    drawRect(IsitekiColors.Glow, Offset(index * cell, 0f), Size(cell, cell), style = Stroke(1.dp.toPx()))
}

/** Línea de horas de sueño, un punto por día en el centro de su columna. */
@Composable
private fun SleepChart(sleep: List<Float?>, selectedIndex: Int?, modifier: Modifier) {
    Canvas(modifier.border(BorderWidth, IsitekiColors.Line)) {
        val cell = size.width / sleep.size.coerceAtLeast(1)
        fun y(h: Float) = size.height * (1f - (h.coerceIn(0f, SLEEP_SCALE_MAX) / SLEEP_SCALE_MAX))
        // Guías de 4 h y 8 h.
        listOf(4f, 8f).forEach { h ->
            drawLine(
                IsitekiColors.Line,
                Offset(0f, y(h)),
                Offset(size.width, y(h)),
                1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            )
        }
        selectedIndex?.let {
            drawLine(IsitekiColors.Glow, Offset(it * cell + cell / 2, 0f), Offset(it * cell + cell / 2, size.height), 1.dp.toPx())
        }
        var previous: Offset? = null
        sleep.forEachIndexed { i, h ->
            if (h == null) {
                previous = null // sin dato: la línea se corta
                return@forEachIndexed
            }
            val point = Offset(i * cell + cell / 2, y(h))
            previous?.let { drawLine(IsitekiColors.White, it, point, 1.5.dp.toPx()) }
            val dot = 4.dp.toPx()
            drawRect(IsitekiColors.White, Offset(point.x - dot / 2, point.y - dot / 2), Size(dot, dot))
            previous = point
        }
    }
}

@Composable
private fun Legend() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl, vertical = Spacing.l),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            CellState.DONE to "CUMPLIDO",
            CellState.MISSED to "FALLADO",
            CellState.PENDING to "SIN REG.",
            CellState.NOT_SCHEDULED to "LIBRE",
        ).forEach { (cell, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(12.dp)) { drawCell(cell, Offset.Zero, size.height) }
                Spacer(Modifier.width(Spacing.xs))
                SectionLabel(label)
            }
        }
    }
}

/** Pie estilo HUD con el día seleccionado. */
@Composable
private fun HudFooter(detail: DayDetail) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(IsitekiColors.Surface)
            .border(BorderWidth, IsitekiColors.Line)
            .padding(horizontal = Spacing.xl, vertical = Spacing.m),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SectionLabel("// ${detail.dateLabel}")
            SectionLabel("${detail.doneCount}/${detail.scheduledCount} · SUEÑO ${detail.sleepLabel}")
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            detail.moment ?: "// SIN MOMENTO MEMORABLE",
            style = if (detail.moment != null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelMedium,
            color = if (detail.moment != null) IsitekiColors.White else IsitekiColors.Muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
