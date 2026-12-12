package com.isiteki.app.feature.month

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/**
 * MES (D-040), de arriba abajo: selector, resumen simple, `PREPARA ENERO ›` cuando toca, línea del
 * sistema (solo el mes en curso), calendario de calor (con la reflexión debajo en un mes pasado),
 * semanas, horas, plan del mes, sueño y cumplimiento, lo mejor del mes y la comparación con el anterior.
 */
internal fun LazyListScope.monthContent(state: MonthUiState, allNotes: Boolean, onToggleNotes: () -> Unit, actions: MonthActions) {
    val o = state.overview
    item(key = "month-nav") { PeriodSelector(state.title, true, state.canGoNext, actions.onPrevious, actions.onNext) }
    item(key = "month-summary") { QuickSummary(o.summary) }
    prepareItem(state, actions)
    o.nextStep?.let { line -> item(key = "month-line") { SystemLine(line) } }
    item(key = "month-heat") { HeatCalendar(o.leadingBlanks, o.heat, actions.onOpenDay) }
    state.reflection?.let { line ->
        item(key = "month-reflection") {
            Text(
                line,
                style = monoStyle(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.padding(start = SideMargin, top = Spacing.s),
            )
        }
    }
    item(key = "month-weeks") { WeekStrip(o.weeks) }
    item(key = "month-hours") { HoursSection("HORAS DE ESTE MES", o.hours) }
    planSection(state, actions)
    item(key = "month-sleep") { SleepSection("SUEÑO Y CUMPLIMIENTO", o.sleep) }
    item(key = "month-notes") {
        val more = o.allNotes.size > o.notes.size
        NotesSection(
            title = "LO MEJOR DEL MES",
            notes = if (allNotes) o.allNotes else o.notes,
            emptyText = "Sin notas este mes.",
            onOpen = actions.onOpenDay,
            link = if (more) (if (allNotes) "MENOS ›" else "VER TODAS ›") else null,
            onLink = onToggleNotes,
        )
    }
    o.comparison?.let { c -> item(key = "month-comparison") { ComparisonSection(c) } }
}

/** `PREPARA ENERO ›` cuando toca (del 25 al 7 y sin preparar). */
internal fun LazyListScope.prepareItem(state: MonthUiState, actions: MonthActions) {
    val target = state.prepare ?: return
    val label = state.prepareLabel ?: return
    item(key = "prepare") { PrepareBanner(label) { actions.onPrepare(target) } }
}
