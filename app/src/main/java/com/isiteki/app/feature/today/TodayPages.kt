package com.isiteki.app.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

internal const val TAB_TODAY = 0

/** Pestañas de texto HOY · AYER (Fase 3.1, §2): la activa en blanco con una línea de 2 dp debajo. */
@Composable
internal fun DayTabs(selected: Int, yesterdayDot: Boolean, onSelect: (Int) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = SideMargin - Spacing.m)) {
            listOf("HOY", if (yesterdayDot) "AYER ·" else "AYER").forEachIndexed { index, label ->
                val active = index == selected
                Column(
                    Modifier
                        .clickable(role = Role.Tab, onClick = { onSelect(index) })
                        .padding(horizontal = Spacing.m)
                        .semantics {
                            contentDescription =
                                if (index == TAB_TODAY) {
                                    "Hoy"
                                } else if (yesterdayDot) {
                                    "Ayer, con pendientes"
                                } else {
                                    "Ayer"
                                }
                        },
                ) {
                    Text(
                        label,
                        style = mono(13),
                        color = if (active) IsitekiColors.White else IsitekiColors.Muted,
                        modifier = Modifier.padding(top = Spacing.m, bottom = Spacing.s),
                    )
                    Box(
                        Modifier
                            .width(if (index == TAB_TODAY) 28.dp else 44.dp)
                            .height(2.dp)
                            .background(if (active) IsitekiColors.White else IsitekiColors.Black),
                    )
                }
            }
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

@Composable
internal fun TodayPage(state: TodayUiState, actions: TodayActions, streakFx: StreakFx) {
    val date = state.date
    val row: @Composable (HabitRowUi) -> Unit = { row ->
        HabitRow(
            row,
            date,
            state.micro,
            actions,
            onCheck = { date?.let { actions.toggle(row.id, it, !row.done, false) } },
            onOpen = { actions.openSolo(row.id) },
            timeColumn = state.timeColumn,
        )
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xl)) {
        item { StreakBlock(state, streakFx, actions.openStreakHelp) }
        if (state.lowMoodCard) item { LowMoodCard(actions.dismissLowMood) }
        if (state.planToday && date != null) {
            item { PlanLine("PLANIFICA HOY · 30 s ›", IsitekiColors.White) { actions.openPlan(date) } }
        }
        item { SectionTitle("HOY  ${state.todayCount}") }
        if (state.noHabitsToday) {
            item { EmptyToday(actions.openMonth) }
        }
        items(state.habits, key = { "d-${it.id}" }) { row(it) }
        if (state.weekly.isNotEmpty()) {
            item { SectionTitle("ESTA SEMANA") }
            items(state.weekly, key = { "w-${it.id}" }) { row(it) }
        }
        skippedSection(state, actions)
        // Tareas sueltas (D-041): debajo de los hábitos, que siguen siendo lo primero.
        item { TodayTasksBlock(actions.openTasks) }
        val tomorrow = state.tomorrowDate
        if (state.planTomorrow && tomorrow != null) {
            item { PlanLine("Planifica mañana ›", IsitekiColors.Secondary) { actions.openPlan(tomorrow) } }
        }
        state.notice?.let { notice -> item { Hint(notice) } }
    }
}

/**
 * Pestaña AYER: las mismas filas que HOY, para ayer. Un toque marca ayer (la fecha es siempre la de
 * la pestaña que se ve, D-016). Con la revisión confirmada queda en solo lectura.
 */
@Composable
internal fun YesterdayPage(state: TodayUiState, actions: TodayActions) {
    val date = state.yesterdayDate
    val onClick: (HabitRowUi) -> (() -> Unit)? = { row ->
        if (state.yesterdayEditable && date != null) ({ actions.toggle(row.id, date, !row.done, true) }) else null
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xl)) {
        item { SectionTitle(state.yesterdayTitle) }
        state.yesterdayClosedLine?.let { line -> item { Hint(line) } }
        if (!state.loading && state.yesterdayHabits.isEmpty() && state.yesterdayWeekly.isEmpty()) {
            item { Hint("Ayer no tenías hábitos.") }
        }
        items(state.yesterdayHabits, key = { "yd-${it.id}" }) { row ->
            HabitRow(row, date, state.micro, actions, onCheck = onClick(row))
        }
        if (state.yesterdayWeekly.isNotEmpty()) {
            item { SectionTitle("ESTA SEMANA") }
            items(state.yesterdayWeekly, key = { "yw-${it.id}" }) { row ->
                HabitRow(row, date, state.micro, actions, onCheck = onClick(row))
            }
        }
        if (state.reviewAvailable && date != null) {
            item {
                Text(
                    "Revisión de la mañana: sueño y lo mejor del día ›",
                    style = mono(12),
                    color = IsitekiColors.Secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = { actions.openFullReview(date) })
                        .padding(horizontal = SideMargin, vertical = Spacing.l),
                )
            }
        }
        state.notice?.let { notice -> item { Hint(notice) } }
    }
}
