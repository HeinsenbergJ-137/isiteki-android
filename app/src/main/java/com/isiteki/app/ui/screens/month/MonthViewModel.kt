package com.isiteki.app.ui.screens.month

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.DateProvider
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.MorningReviewRepository
import com.isiteki.app.domain.rules.CellState
import com.isiteki.app.domain.rules.buildMonthGrid
import com.isiteki.app.ui.formatDay
import com.isiteki.app.ui.formatMonth
import com.isiteki.app.ui.formatSleep
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

data class MonthRowUi(
    val id: String,
    val title: String,
    val type: HabitType,
    val archived: Boolean,
    val cells: List<CellState>,
    val percentLabel: String,
)

/** Pie HUD del día seleccionado. */
data class DayDetail(
    val dayIndex: Int,
    val dateLabel: String,
    val sleepLabel: String,
    val moment: String?,
    val doneCount: Int,
    val scheduledCount: Int,
)

data class MonthUiState(
    val loading: Boolean = true,
    val title: String = "",
    val canGoNext: Boolean = false,
    val days: List<Int> = emptyList(),
    val todayIndex: Int? = null,
    val rows: List<MonthRowUi> = emptyList(),
    val sleep: List<Float?> = emptyList(),
    val selected: DayDetail? = null,
)

/** Pestaña Mes: cuadrícula hábitos × días, sueño en el mismo eje y momento memorable. */
class MonthViewModel(
    dates: DateProvider,
    habits: HabitRepository,
    logs: HabitLogRepository,
    reviews: MorningReviewRepository,
) : ViewModel() {

    /** Primer día del mes mostrado; `null` = mes en curso. */
    private val shownMonth = MutableStateFlow<LocalDate?>(null)
    private val selectedDate = MutableStateFlow<LocalDate?>(null)
    private val today = dates.today

    val state: StateFlow<MonthUiState> = combine(
        dates.today,
        habits.observeHabits(),
        logs.observeLogs(),
        reviews.observeReviews(),
        combine(shownMonth, selectedDate) { m, s -> m to s },
    ) { today, allHabits, allLogs, allReviews, (shown, selected) ->
        val currentMonth = LocalDate(today.year, today.month, 1)
        val monthStart = shown ?: currentMonth
        val grid = buildMonthGrid(monthStart.year, monthStart.month, allHabits, allLogs, allReviews, today)
        val day = selected?.takeIf { it in grid.days } ?: today.takeIf { it in grid.days }
        val dayIndex = day?.let { grid.days.indexOf(it) }
        MonthUiState(
            loading = false,
            title = formatMonth(grid.year, grid.month),
            canGoNext = monthStart < currentMonth,
            days = grid.days.map { it.day },
            todayIndex = grid.days.indexOf(today).takeIf { it >= 0 },
            rows = grid.rows.map { row ->
                MonthRowUi(
                    id = row.habit.habit.id,
                    title = row.habit.habit.title,
                    type = row.habit.habit.type,
                    archived = row.habit.habit.archivedOn != null,
                    cells = row.cells,
                    percentLabel = row.percent?.let { "$it%" } ?: "--%",
                )
            },
            sleep = grid.sleep,
            selected = if (day == null || dayIndex == null) {
                null
            } else {
                DayDetail(
                    dayIndex = dayIndex,
                    dateLabel = formatDay(day),
                    sleepLabel = formatSleep(grid.sleep[dayIndex]),
                    moment = grid.moments[day],
                    doneCount = grid.rows.count { it.cells[dayIndex] == CellState.DONE },
                    scheduledCount = grid.rows.count {
                        it.cells[dayIndex] != CellState.NOT_SCHEDULED && it.cells[dayIndex] != CellState.FUTURE
                    },
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthUiState())

    fun previousMonth() = moveMonth(-1)

    fun nextMonth() {
        if (state.value.canGoNext) moveMonth(1)
    }

    fun selectDay(index: Int) {
        val shown = shownMonth.value ?: LocalDate(today.value.year, today.value.month, 1)
        val days = state.value.days
        if (index !in days.indices) return
        selectedDate.value = LocalDate(shown.year, shown.month, days[index])
    }

    private fun moveMonth(delta: Int) {
        val t = today.value
        shownMonth.update { current ->
            val base = current ?: LocalDate(t.year, t.month, 1)
            if (delta > 0) base.plus(delta, DateTimeUnit.MONTH) else base.minus(-delta, DateTimeUnit.MONTH)
        }
        selectedDate.value = null
    }
}
