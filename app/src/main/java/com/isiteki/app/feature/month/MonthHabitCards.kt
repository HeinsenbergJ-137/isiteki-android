package com.isiteki.app.feature.month

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.StripCell
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.ReorderableList
import com.isiteki.app.ui.components.leadBorder
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/** Clave del selector de HÁBITOS. */
internal const val HABITS_KEY = "habits"

/** Clave de la cabecera fija de la cuadrícula: HÁBITOS > CUADRÍCULA abre con ella arriba y hoy a la vista. */
internal const val GRID_HEADER_KEY = "grid-header"

private val CardHeight = 112.dp

/**
 * HÁBITOS (D-040): `TARJETAS · CUADRÍCULA`, `PREPARA ENERO ›` cuando toca, las tarjetas por tipo
 * (o la cuadrícula del método), `+ AÑADIR HÁBITO` y los archivados plegados. Mes sigue siendo el único
 * sitio donde se crean, editan, archivan y reordenan hábitos (D-031).
 */
internal fun LazyListScope.habitsContent(
    state: MonthUiState,
    gridScroll: ScrollState,
    showArchived: Boolean,
    onToggleArchived: () -> Unit,
    actions: MonthActions,
) {
    item(key = HABITS_KEY) { HabitsViewToggle(state.habitsGrid, actions.onHabitsGrid) }
    prepareItem(state, actions)
    if (state.habitsGrid) {
        item(key = "grid-nav") { PeriodSelector(state.title, true, state.canGoNext, actions.onPrevious, actions.onNext) }
        item(key = "grid-legend") { GridLegend(state.groups, actions.onOpenHabitSheet) }
        stickyHeader(key = GRID_HEADER_KEY) { MonthGridHeader(state, gridScroll, actions.onOpenHabitSheet) }
        item(key = "grid") { MonthGrid(state, gridScroll, actions.onOpenDay) }
    } else {
        state.cards.forEach { group ->
            item(key = "cards-${group.label}") { SectionTitle(group.label) }
            item(key = "cards-list-${group.label}") {
                ReorderableList(
                    items = group.cards,
                    idOf = { it.id },
                    failures = state.reorderFailures,
                    handleLabel = { "Reordenar ${it.title}" },
                    onReorder = actions.onReorderGroup,
                    rowHeight = CardHeight,
                ) { card ->
                    HabitCard(card, Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button) { actions.onOpenHabitSheet(card.id) })
                }
            }
        }
    }
    item(key = "habits-add") {
        Text(
            "+ AÑADIR HÁBITO",
            style = monoStyle(13),
            color = IsitekiColors.White,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = actions.onNewHabit)
                .padding(horizontal = SideMargin, vertical = Spacing.l),
        )
    }
    archivedHabits(state.archived, showArchived, onToggleArchived)
}

/** Selector segmentado `TARJETAS · CUADRÍCULA`: el activo relleno de blanco. */
@Composable
private fun HabitsViewToggle(grid: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.m).border(BorderWidth, IsitekiColors.Secondary)) {
        listOf(false to "TARJETAS", true to "CUADRÍCULA").forEach { (value, label) ->
            val active = value == grid
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .background(if (active) IsitekiColors.White else IsitekiColors.Black)
                    .clickable(role = Role.Tab) { onChange(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = monoStyle(12), color = if (active) IsitekiColors.Black else IsitekiColors.Secondary)
            }
        }
    }
}

/**
 * Tarjeta: nombre completo y `3 de 4`, la línea `Mente · 10 min · todos los días · 30 min este mes` y
 * la tira del mes. El protagonista lleva su borde de 2 dp y la etiqueta `PROTAGONISTA`.
 */
@Composable
private fun HabitCard(card: HabitCardUi, modifier: Modifier) {
    Column(
        modifier
            .leadBorder(card.lead)
            .semantics { contentDescription = "${card.title}, ${card.counter}" + if (card.lead) ", protagonista" else "" }
            .padding(start = SideMargin, end = Spacing.s, top = Spacing.s, bottom = Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(
                card.title,
                style = MaterialTheme.typography.titleMedium,
                color = IsitekiColors.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(card.counter, style = monoStyle(12), color = IsitekiColors.White)
        }
        if (card.lead) Text("PROTAGONISTA", style = monoStyle(10), color = IsitekiColors.White)
        Text(card.detail, style = monoStyle(10), color = IsitekiColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        card.upcoming?.let { Text(it, style = monoStyle(10), color = IsitekiColors.Muted, maxLines = 1) }
        MonthStrip(card.strip, card.todayIndex)
    }
}

/** Tira del mes: una casilla por día. Hecho en blanco, antes de la app rayado, no toca muy tenue, hoy con borde. */
@Composable
private fun MonthStrip(strip: List<StripCell>, todayIndex: Int?) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(10.dp)
            .drawBehind {
                val gap = 1.dp.toPx()
                val w = (size.width - gap * (strip.size - 1)) / strip.size
                strip.forEachIndexed { i, cell ->
                    val topLeft = Offset(i * (w + gap), 0f)
                    val cellSize = Size(w, size.height)
                    when (cell) {
                        StripCell.DONE -> drawRect(IsitekiColors.White, topLeft, cellSize)
                        StripCell.NOT_DUE -> drawRect(IsitekiColors.Surface, topLeft, cellSize)
                        StripCell.BEFORE_APP -> {
                            drawRect(IsitekiColors.Surface, topLeft, cellSize)
                            drawLine(IsitekiColors.Line, Offset(topLeft.x, size.height), Offset(topLeft.x + w, 0f), 1.dp.toPx())
                        }
                        StripCell.OPEN -> drawRect(IsitekiColors.Line, topLeft, cellSize, style = Stroke(1.dp.toPx()))
                        StripCell.FUTURE -> drawRect(IsitekiColors.Line.copy(alpha = 0.5f), topLeft, cellSize, style = Stroke(1.dp.toPx()))
                    }
                    if (i == todayIndex) drawRect(IsitekiColors.White, topLeft, cellSize, style = Stroke(1.5.dp.toPx()))
                }
            },
    )
}

/** Archivados plegados: `ARCHIVADOS (2) ›`; desplegados, en gris y sin asa. */
private fun LazyListScope.archivedHabits(archived: List<MonthHabitUi>, showArchived: Boolean, onToggleArchived: () -> Unit) {
    if (archived.isEmpty()) return
    item(key = "habits-archived") {
        Text(
            "ARCHIVADOS (${archived.size}) ${if (showArchived) "▴" else "›"}",
            style = monoStyle(12),
            color = IsitekiColors.Muted,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(role = Role.Button, onClick = onToggleArchived)
                .padding(horizontal = SideMargin, vertical = Spacing.m),
        )
    }
    if (showArchived) {
        items(archived, key = { "archived-${it.id}" }) { habit ->
            Column(Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.m)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    HabitTypeGlyph(habit.type, size = 8.dp, color = IsitekiColors.Muted)
                    Text(habit.title, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.Muted, maxLines = 1)
                }
                Text(habit.detail, style = monoStyle(11), color = IsitekiColors.Muted, maxLines = 1)
            }
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        }
    }
}
