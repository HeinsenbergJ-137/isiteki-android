package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthPlan
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth

// Hábito protagonista del mes (idea 13, D-039). Funciones puras: `today` siempre es parámetro. Solo
// se ve (brillo en Mes, borde en Hoy): no da horas ni toca racha, semana ni hitos.

/**
 * Protagonista de [date]: el del plan de su mes, si ese día el hábito existe ([isActiveOn]: dado de
 * alta, sin archivar y con programación). Un hábito archivado o fuera del mes deja el protagonista
 * vacío esos días, sin reescribir el plan ni el pasado. `null` sin plan o sin protagonista.
 */
fun leadHabitOn(plans: Collection<MonthPlan>, habits: Collection<HabitWithSchedules>, date: LocalDate): String? {
    val id = plans.firstOrNull { it.month == date.yearMonth }?.leadHabitId ?: return null
    val item = habits.firstOrNull { it.habit.id == id } ?: return null
    return id.takeIf { isActiveOn(item, date) }
}

/**
 * Si [item] se puede elegir protagonista de [month] en [today]: existe algún día de [month] desde
 * hoy (o desde el día 1, si el mes aún no ha empezado).
 */
fun canLead(item: HabitWithSchedules, month: YearMonth, today: LocalDate): Boolean {
    val from = maxOf(today, month.firstDay)
    if (from > month.lastDay) return false
    return generateSequence(from) { it.nextDay() }.takeWhile { it <= month.lastDay }.any { isActiveOn(item, it) }
}

/** Hábitos que se pueden elegir protagonista de [month] en [today], en el orden del usuario. */
fun leadChoices(habits: Collection<HabitWithSchedules>, month: YearMonth, today: LocalDate): List<HabitWithSchedules> =
    habits.filter { canLead(it, month, today) }.sortedWith(habitOrder)

/** [current] (o un plan vacío de [month]) con el protagonista [habitId]; `null` lo quita. */
fun planWithLead(current: MonthPlan?, month: YearMonth, habitId: String?): MonthPlan =
    (current ?: MonthPlan(month)).copy(leadHabitId = habitId)
