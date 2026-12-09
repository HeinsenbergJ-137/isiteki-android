package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

// Programación versionada por fecha efectiva (D-002). Editar o archivar un hábito nunca
// reescribe los días pasados: cada día se evalúa con la versión vigente ese día.

/** Versión de programación vigente en [date]: la de mayor `effectiveFrom <= date`, o `null`. */
fun scheduleOn(schedules: Collection<HabitSchedule>, date: LocalDate): HabitSchedule? =
    schedules.filter { it.effectiveFrom <= date }.maxByOrNull { it.effectiveFrom }

/**
 * Si el hábito existe en [date]: dado de alta ([com.isiteki.app.domain.model.Habit.createdOn]
 * `<= date`), sin archivar ese día (`date < archivedOn`) y con una versión de programación vigente.
 */
fun isActiveOn(item: HabitWithSchedules, date: LocalDate): Boolean {
    val habit = item.habit
    if (date < habit.createdOn) return false
    if (habit.archivedOn != null && date >= habit.archivedOn) return false
    return scheduleOn(item.schedules, date) != null
}

/**
 * Si [item] ya está archivado en [date]: su baja tiene efecto ese día o antes. Un archivo con
 * fecha posterior (p. ej., al retroceder la fecha simulada) aún no cuenta: el hábito sigue vigente.
 */
fun isArchivedBy(item: HabitWithSchedules, date: LocalDate): Boolean = item.habit.archivedOn?.let { it <= date } ?: false

/** Cadencia vigente en [date] si el hábito está activo ese día, o `null`. */
fun cadenceOn(item: HabitWithSchedules, date: LocalDate): Cadence? =
    if (isActiveOn(item, date)) scheduleOn(item.schedules, date)?.cadence else null

/**
 * Si el hábito está programado en [date]: activo ese día y con el día de la semana en su versión
 * de días fijos. Un hábito de «N veces por semana» no está programado ningún día concreto.
 */
fun isScheduled(item: HabitWithSchedules, date: LocalDate): Boolean {
    val cadence = cadenceOn(item, date) as? Cadence.Days ?: return false
    return date.dayOfWeek in cadence.days
}

/** Si [item] es un hábito de «N veces por semana» activo en [date]. */
fun isWeeklyOn(item: HabitWithSchedules, date: LocalDate): Boolean = cadenceOn(item, date) is Cadence.TimesPerWeek

/**
 * Hábitos programados en [date] (días fijos), en su orden de la pantalla Hoy, con sus valores de ese
 * día ([on], D-031).
 */
fun scheduledOn(items: Collection<HabitWithSchedules>, date: LocalDate): List<HabitWithSchedules> =
    items.filter { isScheduled(it, date) }.map { it.on(date) }.sortedWith(habitOrder)

/** Hábitos de «N veces por semana» activos en [date], en su orden de Hoy y con sus valores de ese día. */
fun weeklyOn(items: Collection<HabitWithSchedules>, date: LocalDate): List<HabitWithSchedules> =
    items.filter { isWeeklyOn(it, date) }.map { it.on(date) }.sortedWith(habitOrder)

/** Si algún hábito estaba programado en [date] (días fijos). */
fun anyScheduled(items: Collection<HabitWithSchedules>, date: LocalDate): Boolean =
    items.any { isScheduled(it, date) }

/** Orden del usuario en Hoy. */
val habitOrder: Comparator<HabitWithSchedules> = compareBy({ it.habit.sortOrder }, { it.habit.title })

/** Rango de «N veces por semana». */
const val TIMES_PER_WEEK_MIN = 1
const val TIMES_PER_WEEK_MAX = 6

/** Si [cadence] es válida: al menos un día, o entre 1 y 6 veces por semana. */
fun isValidCadence(cadence: Cadence): Boolean = when (cadence) {
    is Cadence.Days -> cadence.days.isNotEmpty()
    is Cadence.TimesPerWeek -> cadence.times in TIMES_PER_WEEK_MIN..TIMES_PER_WEEK_MAX
}

/** Todos los días de la semana: la cadencia por defecto al crear un hábito. */
val EVERY_DAY: Cadence = Cadence.Days(DayOfWeek.entries.toSet())

/**
 * Nuevas versiones de programación al cambiar la cadencia de un hábito desde [from] (normalmente
 * hoy; ver [firstEditableDate]). Si ya hay una versión con esa fecha efectiva, se sustituye (como
 * mucho una por día). Las versiones anteriores no se tocan. Es la única copia de la regla: el
 * repositorio la usa y persiste solo la versión con `effectiveFrom == from`.
 */
fun reschedule(
    current: Collection<HabitSchedule>,
    habitId: String,
    cadence: Cadence,
    from: LocalDate,
): List<HabitSchedule> {
    require(isValidCadence(cadence)) { "Cadencia no válida: $cadence" }
    return current.filter { it.effectiveFrom != from } +
        HabitSchedule(habitId = habitId, effectiveFrom = from, cadence = cadence)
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
