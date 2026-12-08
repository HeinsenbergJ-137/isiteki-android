package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.plus

// Cuadrícula mensual hábitos × días con sueño y momentos (D-008). Funciones puras.

/** Estado de una celda hábito × día. */
enum class CellState {
    /** Registrado ese día. */
    DONE,

    /** Programado, día cerrado y sin registro. */
    MISSED,

    /** Programado, día aún abierto (hoy o ayer sin revisión) y sin registro: "sin registro". */
    PENDING,

    /** No programado ese día (incluye antes del alta y desde el archivo). */
    NOT_SCHEDULED,

    /** Aún no ha llegado. */
    FUTURE,
}

data class MonthRow(
    val habit: HabitWithSchedules,
    /** Una celda por día del mes, empezando por el 1. */
    val cells: List<CellState>,
    /** Cumplidos / (cumplidos + fallados) del mes, en %, o `null` si aún no hay días cerrados. */
    val percent: Int?,
    /**
     * Si el hábito ya está archivado visto desde hoy. Un archivo con efecto futuro (tras un día ya
     * cerrado por la revisión, ver [firstEditableDate]) aún no cuenta.
     */
    val archived: Boolean,
)

data class MonthGrid(
    val year: Int,
    val month: Month,
    val days: List<LocalDate>,
    val rows: List<MonthRow>,
    /** Horas de sueño por día (alineadas con [days]); `null` si no hay dato. */
    val sleep: List<Float?>,
    /** Momento memorable por día del mes. */
    val moments: Map<LocalDate, String>,
)

/** Días del mes [month] de [year], del 1 al último. */
fun daysOfMonth(year: Int, month: Month): List<LocalDate> {
    val first = LocalDate(year, month, 1)
    val next = first.plus(1, DateTimeUnit.MONTH)
    return generateSequence(first) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it < next }.toList()
}

/** Estado de [item] en [date] visto desde [today]. */
fun cellState(
    item: HabitWithSchedules,
    date: LocalDate,
    today: LocalDate,
    doneDates: Set<LocalDate>,
    reviewedDates: Set<LocalDate>,
): CellState = when {
    date > today -> CellState.FUTURE
    date in doneDates -> CellState.DONE
    !isScheduled(item, date) -> CellState.NOT_SCHEDULED
    isDayOpen(date, today, reviewedDates) -> CellState.PENDING
    else -> CellState.MISSED
}

/** % de cumplimiento: los días pendientes, futuros y no programados no cuentan. */
fun completionPercent(cells: Collection<CellState>): Int? {
    val done = cells.count { it == CellState.DONE }
    val closed = done + cells.count { it == CellState.MISSED }
    return if (closed == 0) null else Math.round(done * 100f / closed)
}

/**
 * Construye la cuadrícula del mes. Aparecen los hábitos activos en algún día del mes
 * (alta antes de fin de mes y archivo posterior al inicio del mes **y** a su alta: uno archivado el
 * mismo día del alta no estuvo activo nunca) y los que tengan registros en él.
 */
fun buildMonthGrid(
    year: Int,
    month: Month,
    habits: List<HabitWithSchedules>,
    logs: List<HabitLog>,
    reviews: List<MorningReview>,
    today: LocalDate,
): MonthGrid {
    val days = daysOfMonth(year, month)
    val first = days.first()
    val last = days.last()
    val reviewedDates = reviews.map { it.reviewedDate }.toSet()
    val doneByHabit = logs.groupBy({ it.habitId }, { it.localDate }).mapValues { (_, d) -> d.toSet() }

    val rows = habits
        .filter { item ->
            val h = item.habit
            val activeInMonth = h.createdOn <= last && (h.archivedOn == null || h.archivedOn > maxOf(first, h.createdOn))
            val loggedInMonth = doneByHabit[h.id].orEmpty().any { it in first..last }
            activeInMonth || loggedInMonth
        }
        .sortedWith(compareBy({ isArchivedBy(it, today) }, { it.habit.sortOrder }, { it.habit.title }))
        .map { item ->
            val done = doneByHabit[item.habit.id].orEmpty()
            val cells = days.map { cellState(item, it, today, done, reviewedDates) }
            MonthRow(item, cells, completionPercent(cells), archived = isArchivedBy(item, today))
        }

    val sleepMap = sleepByWakeDate(reviews)
    return MonthGrid(
        year = year,
        month = month,
        days = days,
        rows = rows,
        sleep = days.map { sleepMap[it] },
        moments = reviews
            .filter { it.reviewedDate in first..last && it.memorableMoment != null }
            .associate { it.reviewedDate to it.memorableMoment!! },
    )
}

/** Si [item] ya está archivado en [today]: su baja tiene efecto hoy o antes. */
private fun isArchivedBy(item: HabitWithSchedules, today: LocalDate): Boolean =
    item.habit.archivedOn?.let { it <= today } ?: false
