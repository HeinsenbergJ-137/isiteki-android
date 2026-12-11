package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

// Pestaña SEMANA de Mes (D-040). Lecturas puras sobre `weekCompletion` y `weeklyTarget` (D-020).

/**
 * Fila de COMPROMISOS DE LA SEMANA: una celda por día (lunes a domingo, la misma de la cuadrícula) y
 * el contador [done]/[target]. En un semanal el objetivo es el exigible de D-020 y [partial] dice si es
 * menor que N; lo hecho de más no pasa del objetivo (como en el % de la semana).
 */
data class WeekCommitment(
    val habitId: String,
    val cells: List<MonthCell>,
    val done: Int,
    val target: Int,
    val weekly: Boolean,
    val partial: Boolean,
    /** Cuánto puede sumar aún al contador: días que tocan, sin marcar y todavía marcables o por llegar. */
    val possible: Int,
    /** Hoy toca y aún se puede marcar (un semanal, solo si le falta algo). */
    val openToday: Boolean,
) {
    /** Aún le falta algo esta semana. */
    val missing: Boolean get() = done < target
}

/**
 * Todo lo de la semana de [monday]: cumplimiento, cuántos cumplimientos faltan para el 70 %
 * ([needed], `null` si no se espera nada), minutos, el calor de cada día, los compromisos (primero
 * los que aún faltan, después en el orden del usuario) y los minutos por área.
 */
data class WeekOverview(
    val monday: LocalDate,
    val state: WeekState,
    val completion: WeekCompletion,
    val needed: Int?,
    val minutes: Long,
    val days: List<DayHeat>,
    val commitments: List<WeekCommitment>,
    val areaMinutes: List<Pair<Area, Long>>,
) {
    /** Cumplimientos que aún caben esta semana (hoy, ayer abierto y los días que faltan). */
    val reachable: Int get() = commitments.sumOf { it.possible }

    /** Hábitos que hoy tocan y aún se pueden marcar. */
    val openToday: Int get() = commitments.count { it.openToday }
}

/** Cumplimientos que faltan para llegar al 70 % de [week]; 0 si ya cuenta, `null` si no se espera nada. */
fun neededToCount(week: WeekCompletion): Int? {
    if (week.expected == 0) return null
    val required = (WEEK_COUNTS_PERCENT * week.expected + 99) / 100
    return maxOf(0, required - week.done)
}

/** Vista SEMANA de la semana que empieza en [monday] (D-040). */
fun weekOverview(monday: LocalDate, facts: MonthFacts): WeekOverview {
    require(monday == weekStart(monday)) { "La semana empieza en lunes" }
    val days = weekDays(monday)
    val completion = weekCompletion(facts.habits, facts.earned, monday)
    val commitments = facts.habits.sortedWith(habitOrder)
        .filter { item -> days.any { isDueOn(item, it) } }
        .map { weekCommitment(it, monday, facts) }
    return WeekOverview(
        monday = monday,
        state = weekState(facts.habits, facts.earned, monday, facts.today, facts.startDate),
        completion = completion,
        needed = neededToCount(completion),
        minutes = minutesIn(days.first()..days.last(), facts),
        days = days.map { dayHeat(it, facts) },
        // `sortedBy` es estable: dentro de cada bloque se queda el orden del usuario.
        commitments = commitments.sortedBy { !it.missing },
        areaMinutes = areaMinutesIn(days.first()..days.last(), facts),
    )
}

private fun weekCommitment(item: HabitWithSchedules, monday: LocalDate, facts: MonthFacts): WeekCommitment {
    val id = item.habit.id
    val days = weekDays(monday)
    val done = facts.earned.filter { it.habitId == id }.map { it.localDate }.toSet()
    val skipped = facts.dayPlans.filter { it.habitId == id && it.skipped }.map { it.localDate }.toSet()
    val fixedDays = days.filter { isScheduled(item, it) }
    val target = weeklyTarget(item, monday)
    val weeklyDone = target?.let { minOf(weeklyDone(item, facts.earned, monday), it.required) } ?: 0
    // Un día suma si aún no ha llegado o sigue abierto (hoy y ayer sin revisión), y no está marcado.
    val stillOpen = { d: LocalDate -> d !in done && (d > facts.today || isDayOpen(d, facts.today, facts.reviewedDates)) }
    val weeklyLeft = target?.let { t -> minOf(t.required - weeklyDone, days.count { isWeeklyOn(item, it) && stillOpen(it) }) } ?: 0
    val today = facts.today
    return WeekCommitment(
        habitId = id,
        cells = days.map { monthCell(item, it, facts.today, done, skipped, facts.reviewedDates) },
        done = fixedDays.count { it in done } + weeklyDone,
        target = fixedDays.size + (target?.required ?: 0),
        weekly = target != null,
        partial = target?.isPartial == true,
        possible = fixedDays.count(stillOpen) + weeklyLeft,
        openToday = today in days && today !in done && when {
            isScheduled(item, today) -> true
            isWeeklyOn(item, today) -> weeklyLeft > 0
            else -> false
        },
    )
}

/** Primer lunes que se puede ver en SEMANA: el de la semana del primer día en la app. */
fun firstWeek(facts: MonthFacts): LocalDate = weekStart(minOf(facts.startDate, facts.today))

/** Lunes de la semana anterior a [monday]. */
fun previousWeek(monday: LocalDate): LocalDate = monday.minus(7, DateTimeUnit.DAY)
