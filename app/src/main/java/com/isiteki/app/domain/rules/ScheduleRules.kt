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
 * Nuevas versiones de programación al cambiar los días de un hábito desde [from] (normalmente
 * hoy; ver [firstEditableDate]). Si ya hay una versión con esa fecha efectiva, se sustituye (como
 * mucho una por día). Las versiones anteriores no se tocan. Es la única copia de la regla: el
 * repositorio la usa y persiste solo la versión con `effectiveFrom == from`.
 */
fun reschedule(
    current: Collection<HabitSchedule>,
    habitId: String,
    newDays: Set<kotlinx.datetime.DayOfWeek>,
    from: LocalDate,
): List<HabitSchedule> {
    require(newDays.isNotEmpty()) { "Un hábito necesita al menos un día programado" }
    return current.filter { it.effectiveFrom != from } +
        HabitSchedule(habitId = habitId, effectiveFrom = from, daysOfWeek = newDays)
}

/**
 * Primer día al que puede afectar un cambio de hábito (archivar o reprogramar) hecho [today]: hoy,
 * salvo que una revisión confirmada ya haya cerrado hoy o un día posterior (reloj que retrocede por
 * un cambio de zona horaria). El cierre manda sobre el reloj (D-003): un cambio nunca reescribe el
 * estado de un día ya confirmado ni devuelve un escudo ya gastado.
 *
 * @param lastReviewedDate último día cerrado por una revisión confirmada, o `null` si no hay.
 */
fun firstEditableDate(today: LocalDate, lastReviewedDate: LocalDate?): LocalDate =
    if (lastReviewedDate != null && lastReviewedDate >= today) lastReviewedDate.nextDay() else today
