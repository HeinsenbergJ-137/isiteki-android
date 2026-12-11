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
 * Objetivo de un hábito «N veces por semana» en una semana (D-020, semana parcial).
 *
 * @property times el N de la cadencia (el de su último día activo como semanal en la semana).
 * @property activeDays días de la semana en que existía, sin archivar y con versión semanal (d).
 * @property required objetivo exigible: `ceil(N × d / 7)`. Con d = 7 es N; con d = 0, 0.
 */
data class WeeklyTarget(val times: Int, val activeDays: Int, val required: Int) {
    /** Si la semana exige menos que N porque el hábito no estuvo activo los 7 días. */
    val isPartial: Boolean get() = required < times
}

/** Objetivo exigible: `ceil(times × activeDays / 7)` (D-020). */
fun requiredTimes(times: Int, activeDays: Int): Int {
    require(times in TIMES_PER_WEEK_MIN..TIMES_PER_WEEK_MAX) { "N fuera de rango: $times" }
    require(activeDays in 0..7) { "d fuera de rango: $activeDays" }
    return (times * activeDays + 6) / 7
}

/**
 * Objetivo de [item] en la semana que empieza en [monday], o `null` si no fue semanal ningún día
 * de esa semana (d = 0: no cuenta). Sirve igual para la primera semana en la app, un alta o un
 * archivo a mitad de semana y un cambio de cadencia a mitad de semana.
 */
fun weeklyTarget(item: HabitWithSchedules, monday: LocalDate): WeeklyTarget? {
    val weeklyDays = weekDays(monday).filter { isWeeklyOn(item, it) }
    val last = weeklyDays.lastOrNull() ?: return null
    val times = (cadenceOn(item, last) as Cadence.TimesPerWeek).times
    return WeeklyTarget(times = times, activeDays = weeklyDays.size, required = requiredTimes(times, weeklyDays.size))
}

/** Los 7 días de la semana que empieza en [monday]. */
fun weekDays(monday: LocalDate): List<LocalDate> = (0 until 7).map { monday.plus(it, DateTimeUnit.DAY) }

/**
 * Veces que cuentan para [item] en la semana de [monday]: registros en días en que el hábito era
 * semanal y estaba activo. Las marcas de días fijos de antes de un cambio de cadencia no cuentan.
 */
internal fun weeklyDone(item: HabitWithSchedules, logs: Collection<HabitLog>, monday: LocalDate): Int {
    val sunday = monday.plus(6, DateTimeUnit.DAY)
    return logs.count { it.habitId == item.habit.id && it.localDate in monday..sunday && isWeeklyOn(item, it.localDate) }
}

/**
 * Cumplimiento de la semana que empieza en [monday]. Solo cuenta hábitos que existían cada día
 * (alta y archivo). Cada hábito semanal aporta su objetivo exigible ([weeklyTarget], D-020) y, como
 * hechas, `min(veces hechas, objetivo exigible)`: las marcas de más suman minutos, no %.
 */
fun weekCompletion(habits: Collection<HabitWithSchedules>, logs: Collection<HabitLog>, monday: LocalDate): WeekCompletion {
    require(monday == weekStart(monday)) { "La semana empieza en lunes" }
    val days = weekDays(monday)
    val weekLogs = logs.filter { it.localDate in days.first()..days.last() }
    val loggedDays = weekLogs.groupBy { it.habitId }.mapValues { (_, l) -> l.map { it.localDate }.toSet() }

    var done = 0
    var expected = 0
    for (item in habits) {
        val logged = loggedDays[item.habit.id].orEmpty()
        val scheduledDays = days.filter { isScheduled(item, it) }
        expected += scheduledDays.size
        done += scheduledDays.count { it in logged }
        val target = weeklyTarget(item, monday)
        if (target != null) {
            expected += target.required
            done += minOf(weeklyDone(item, weekLogs, monday), target.required)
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

/**
 * Progreso de un hábito semanal en la semana de [date].
 *
 * @property target objetivo exigible de la semana (D-020), no siempre N.
 * @property isPartial la semana exige menos que N (alta, archivo o cambio de cadencia a mitad).
 */
data class WeeklyProgress(val done: Int, val target: Int, val isPartial: Boolean = false) {
    val isMet: Boolean get() = done >= target

    /** `1/2`, o `2/2 ✓` al cumplir: lo visible nunca pasa del objetivo (`3/2` no existe). */
    val label: String get() = if (isMet) "$target/$target ✓" else "$done/$target"
}

/** Progreso de [item] en la semana de [date], o `null` si ese día no es un hábito semanal activo. */
fun weeklyProgress(item: HabitWithSchedules, logs: Collection<HabitLog>, date: LocalDate): WeeklyProgress? {
    if (!isWeeklyOn(item, date)) return null
    val monday = weekStart(date)
    val target = weeklyTarget(item, monday) ?: return null
    return WeeklyProgress(done = weeklyDone(item, logs, monday), target = target.required, isPartial = target.isPartial)
}
