package com.isiteki.app.feature.month

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.MonthCell
import com.isiteki.app.ui.components.leadBorder
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/**
 * SEMANA (D-040), de arriba abajo: selector, resumen simple, línea del sistema con la barra del 70 %,
 * los 7 días, COMPROMISOS DE LA SEMANA (primero lo que falta), horas, sueño y lo mejor de la semana.
 */
internal fun LazyListScope.weekContent(week: WeekUi, actions: MonthActions) {
    item(key = "week-nav") { PeriodSelector(week.title, week.canGoPrevious, week.canGoNext, actions.onPreviousWeek, actions.onNextWeek) }
    item(key = "week-summary") { QuickSummary(week.summary) }
    week.nextStep?.let { line -> item(key = "week-line") { SystemLine(line, week.progress) } }
    item(key = "week-days") {
        HeatRow(week.days, actions.onOpenDay, Modifier.padding(horizontal = CalendarMargin, vertical = Spacing.s))
    }
    if (week.commitments.isNotEmpty()) {
        item(key = "week-commitments") { SectionTitle("COMPROMISOS DE LA SEMANA") }
        items(week.commitments, key = { "commitment-${it.id}" }) { row ->
            CommitmentRow(row, week.todayIndex) { actions.onOpenHabitSheet(row.id) }
        }
    }
    item(key = "week-hours") { HoursSection("HORAS DE LA SEMANA", week.hours) }
    item(key = "week-sleep") { SleepSection("SUEÑO", week.sleep) }
    if (week.notes.isNotEmpty()) {
        item(key = "week-notes") { NotesSection("LO MEJOR DE LA SEMANA", week.notes, emptyText = null, onOpen = actions.onOpenDay) }
    }
}

/** `Entrenar   ■■□·□□□   3/6`: 7 casillas de lunes a domingo y el contador. El protagonista lleva su borde. */
@Composable
private fun CommitmentRow(row: CommitmentUi, todayIndex: Int?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .leadBorder(row.lead)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${row.title}, ${row.counter}" }
            .padding(horizontal = SideMargin, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Text(
            row.title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (row.missing) IsitekiColors.White else IsitekiColors.Secondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            row.cells.forEachIndexed { i, cell -> WeekBox(cell, today = i == todayIndex) }
        }
        Text(
            row.counter,
            style = monoStyle(11),
            color = IsitekiColors.Secondary,
            modifier = Modifier.width(
                if (row.counter.length >
                    5
                ) {
                    120.dp
                } else {
                    36.dp
                },
            ),
        )
    }
}

/** Casilla de 12 dp: hecho en blanco, no toca muy tenue, hoy con borde blanco. */
@Composable
internal fun WeekBox(cell: MonthCell, today: Boolean, size: androidx.compose.ui.unit.Dp = 12.dp) {
    Box(
        Modifier
            .size(size)
            .background(
                when (cell) {
                    MonthCell.DONE -> IsitekiColors.White
                    MonthCell.NOT_DUE -> IsitekiColors.Surface
                    else -> IsitekiColors.Black
                },
            )
            .border(
                BorderWidth,
                when {
                    today -> IsitekiColors.White
                    cell == MonthCell.NOT_DUE -> IsitekiColors.Surface
                    else -> IsitekiColors.Line
                },
            ),
    )
}
