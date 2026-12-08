package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.LocalDate

// Programación versionada por fecha efectiva (D-002). Editar o archivar un hábito nunca
// reescribe los días pasados: cada día se evalúa con la versión vigente ese día.

/** Versión de programación vigente en [date]: la de mayor `effectiveFrom <= date`, o `null`. */
fun scheduleOn(schedules: Collection<HabitSchedule>, date: LocalDate): HabitSchedule? =
    schedules.filter { it.effectiveFrom <= date }.maxByOrNull { it.effectiveFrom }

/**
 * Si el hábito estaba programado en [date]: dado de alta ([com.isiteki.app.domain.model.Habit.createdOn]
 * `<= date`), sin archivar ese día (`date < archivedOn`) y con el día de la semana en la versión
 * de programación vigente.
 */
fun isScheduled(item: HabitWithSchedules, date: LocalDate): Boolean {
    val habit = item.habit
    if (date < habit.createdOn) return false
    if (habit.archivedOn != null && date >= habit.archivedOn) return false
    val version = scheduleOn(item.schedules, date) ?: return false
    return date.dayOfWeek in version.daysOfWeek
}

/** Hábitos programados en [date], en su orden de la pantalla Hoy. */
fun scheduledOn(items: Collection<HabitWithSchedules>, date: LocalDate): List<HabitWithSchedules> =
    items.filter { isScheduled(it, date) }.sortedWith(compareBy({ it.habit.sortOrder }, { it.habit.title }))

/** Si algún hábito estaba programado en [date]. */
fun anyScheduled(items: Collection<HabitWithSchedules>, date: LocalDate): Boolean =
    items.any { isScheduled(it, date) }

/**
 * Nuevas versiones de programación al cambiar los días de un hábito desde [today].
 * Si ya hay una versión con esa fecha efectiva, se sustituye (como mucho una por día).
 * Las versiones anteriores no se tocan. Es la única copia de la regla: el repositorio la usa y
 * persiste solo la versión con `effectiveFrom == today`.
 */
fun reschedule(
    current: Collection<HabitSchedule>,
    habitId: String,
    newDays: Set<kotlinx.datetime.DayOfWeek>,
    today: LocalDate,
): List<HabitSchedule> {
    require(newDays.isNotEmpty()) { "Un hábito necesita al menos un día programado" }
    return current.filter { it.effectiveFrom != today } +
        HabitSchedule(habitId = habitId, effectiveFrom = today, daysOfWeek = newDays)
}
