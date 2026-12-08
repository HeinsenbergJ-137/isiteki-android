package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// Cumplimiento del día y de la semana (D-015). Funciones puras.

/**
 * Cumplimiento de los hábitos programados (días fijos) de un día.
 *
 * @property done programados ese día con registro.
 * @property scheduled programados ese día.
 */
data class DayCompletion(val done: Int, val scheduled: Int) {
    /** % del día, o `null` si no había nada programado (el día no tiene %). */
    val percent: Int? get() = if (scheduled == 0) null else done * 100 / scheduled

    /** «Día que cuenta»: todos los programados cumplidos, con al menos uno programado. */
    val isFull: Boolean get() = scheduled > 0 && done == scheduled
}

/**
 * Si marcar un hábito completa el día: es uno de los programados, aún no estaba hecho y era el
 * único que faltaba. Dispara la celebración «DÍA QUE CUENTA» (una vez por día).
 */
fun completesDay(before: DayCompletion, isScheduledToday: Boolean, wasDone: Boolean): Boolean =
    isScheduledToday && !wasDone && before.scheduled > 0 && before.done == before.scheduled - 1

fun dayCompletion(habits: Collection<HabitWithSchedules>, logs: Collection<HabitLog>, date: LocalDate): DayCompletion {
    val scheduled = scheduledOn(habits, date)
    val doneIds = logs.filter { it.localDate == date }.map { it.habitId }.toSet()
    return DayCompletion(done = scheduled.count { it.habit.id in doneIds }, scheduled = scheduled.size)
}

/** Una semana cuenta si su cumplimiento es de al menos el 70 %. */
const val WEEK_COUNTS_PERCENT = 70

/**
 * Cumplimiento de la semana (lunes a domingo) que empieza en [monday].
 *
 * @property done cumplimientos de días fijos más, por cada hábito semanal, `min(veces hechas, objetivo)`.
 * @property expected días fijos programados en la semana más los objetivos de los hábitos semanales.
 * @property anyLog si hubo algún registro en la semana.
 */
data class WeekCompletion(val done: Int, val expected: Int, val anyLog: Boolean) {
    /** % de la semana redondeado hacia abajo, o `null` si no se esperaba nada. */
    val percent: Int? get() = if (expected == 0) null else done * 100 / expected

    /** ≥ 70 %, comparado sin redondear. */
    val counts: Boolean get() = expected > 0 && done * 100 >= WEEK_COUNTS_PERCENT * expected
}

/**
 * Cumplimiento de la semana que empieza en [monday]. Solo cuenta hábitos que existían cada día
 * (alta y archivo). Un hábito semanal entra si estuvo activo con cadencia semanal algún día de la
 * semana; su objetivo es el de su último día activo en ella.
 */
fun weekCompletion(habits: Collection<HabitWithSchedules>, logs: Collection<HabitLog>, monday: LocalDate): WeekCompletion {
    require(monday == weekStart(monday)) { "La semana empieza en lunes" }
    val days = (0 until 7).map { monday.plus(it, DateTimeUnit.DAY) }
    val weekLogs = logs.filter { it.localDate in days.first()..days.last() }
    val loggedDays = weekLogs.groupBy { it.habitId }.mapValues { (_, l) -> l.map { it.localDate }.toSet() }

    var done = 0
    var expected = 0
    for (item in habits) {
        val logged = loggedDays[item.habit.id].orEmpty()
        val scheduledDays = days.filter { isScheduled(item, it) }
        expected += scheduledDays.size
        done += scheduledDays.count { it in logged }
        val target = days.lastOrNull { isWeeklyOn(item, it) }
            ?.let { (cadenceOn(item, it) as Cadence.TimesPerWeek).times }
        if (target != null) {
            expected += target
            done += minOf(logged.count { isWeeklyOn(item, it) }, target)
        }
    }
    return WeekCompletion(done = done, expected = expected, anyLog = weekLogs.isNotEmpty())
}

/** Estado de una semana para las vistas del tiempo. */
enum class WeekState {
    /** ≥ 70 %. */
    COUNTED,

    /** Por debajo del 70 %. */
    NOT_COUNTED,

    /** Ningún registro en toda la semana. */
    UNLOGGED,

    /** Toda la semana es anterior a la fecha de inicio en la app. */
    BEFORE_APP,

    /** La semana de hoy, aún abierta. */
    CURRENT,

    /** Aún no ha empezado. */
    FUTURE,
}

fun weekState(
    habits: Collection<HabitWithSchedules>,
    logs: Collection<HabitLog>,
    monday: LocalDate,
    today: LocalDate,
    startDate: LocalDate,
): WeekState {
    val sunday = monday.plus(6, DateTimeUnit.DAY)
    return when {
        monday > today -> WeekState.FUTURE
        sunday >= today -> WeekState.CURRENT
        sunday < startDate -> WeekState.BEFORE_APP
        else -> {
            val week = weekCompletion(habits, logs, monday)
            when {
                !week.anyLog -> WeekState.UNLOGGED
                week.counts -> WeekState.COUNTED
                else -> WeekState.NOT_COUNTED
            }
        }
    }
}

/** Progreso de un hábito semanal en la semana de [date]: veces hechas y objetivo. */
data class WeeklyProgress(val done: Int, val target: Int) {
    val isMet: Boolean get() = done >= target

    /** `1/2`, o `2/2 ✓` al cumplir: lo visible nunca pasa del objetivo (`3/2` no existe). */
    val label: String get() = if (isMet) "$target/$target ✓" else "$done/$target"
}

/** Progreso de [item] en la semana de [date], o `null` si ese día no es un hábito semanal activo. */
fun weeklyProgress(item: HabitWithSchedules, logs: Collection<HabitLog>, date: LocalDate): WeeklyProgress? {
    val cadence = cadenceOn(item, date) as? Cadence.TimesPerWeek ?: return null
    val monday = weekStart(date)
    val sunday = monday.plus(6, DateTimeUnit.DAY)
    // Solo cuentan los días en que la versión vigente era semanal, igual que en [weekCompletion]:
    // las marcas de días fijos de antes de un cambio de cadencia no adelantan el objetivo.
    val done = logs.count { it.habitId == item.habit.id && it.localDate in monday..sunday && isWeeklyOn(item, it.localDate) }
    return WeeklyProgress(done = done, target = cadence.times)
}
