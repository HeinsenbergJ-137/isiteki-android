package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Hora del hábito y plan de un día (D-028). Funciones puras: «hoy» lo da quien llama.
// Un plan solo cambia ese día: nunca la semana ni la racha (`WeekRules` y `StreakRules` no lo leen).
// Quitar de hoy no es cumplir ni librar: el hábito sigue exigido.

/**
 * Hora efectiva de [habit] el día de [plan] (D-028): sin hora si el plan la quita (`clearTime`); si
 * no, la del plan o, si no tiene, la del hábito. `null` = sin hora.
 */
fun effectiveTime(habit: Habit, plan: DayPlan?): LocalTime? = when {
    plan?.clearTime == true -> null
    else -> plan?.startTime ?: habit.startTime
}

/**
 * Minutos efectivos de [habit] el día de [plan] (D-028): los del plan o, si no tiene, los del hábito.
 * Son los que congela el registro de ese día ([HabitLog.minutes][com.isiteki.app.domain.model.HabitLog]).
 * Los del plan se ajustan a [dayMinutesRange] del hábito **vigente**: si después de planificar 240 se
 * baja el hábito a 10, el día vale 20 (agenda, aviso y registro). Lo ya registrado no cambia.
 */
fun effectiveMinutes(habit: Habit, plan: DayPlan?): Int = plan?.minutes?.let { clampDayMinutes(habit, it) } ?: habit.minutes

/** [minutes] dentro de [dayMinutesRange] de [habit], en el paso válido más cercano por debajo. */
fun clampDayMinutes(habit: Habit, minutes: Int): Int {
    val range = dayMinutesRange(habit)
    val clamped = minutes.coerceIn(range.first, range.last)
    return clamped - (clamped - range.first) % range.step
}

/**
 * Minutos que admite un día de [habit] (D-028): de 5 a `min(240, minutos del hábito × 2)`, en pasos
 * de 5. «Hoy entreno 90 en vez de 45» vale; un hábito de 10 min no se convierte en 4 h.
 */
fun dayMinutesRange(habit: Habit): IntProgression =
    HABIT_MINUTES_MIN..minOf(HABIT_MINUTES_MAX, habit.minutes * 2) step HABIT_MINUTES_STEP

/** Si [minutes] es un valor válido para un día de [habit] ([dayMinutesRange]). */
fun isValidDayMinutes(habit: Habit, minutes: Int): Boolean = minutes in dayMinutesRange(habit)

/** Días que se pueden planificar visto desde [today] (D-028): hoy y mañana. Nunca el pasado, tampoco ayer. */
fun isPlannableDate(date: LocalDate, today: LocalDate): Boolean = date == today || date == today.nextDay()

/** Si [item] toca en [date]: programado ese día (días fijos) o semanal activo esa semana. */
fun isDueOn(item: HabitWithSchedules, date: LocalDate): Boolean = isScheduled(item, date) || isWeeklyOn(item, date)

/** Hábitos que tocan en [date] ([isDueOn]), en el orden del usuario. */
fun dueOn(items: Collection<HabitWithSchedules>, date: LocalDate): List<HabitWithSchedules> =
    items.filter { isDueOn(it, date) }.sortedWith(habitOrder)

/** Resultado de comprobar un plan antes de guardarlo. */
enum class PlanCheck {
    OK,

    /** El día ya pasó (también ayer): el pasado no se planifica. */
    PAST,

    /** Más allá de mañana. */
    TOO_FAR,

    /** El hábito no toca ese día: ni programado ni semanal activo (incluye archivado o aún sin alta). */
    NOT_DUE,

    /** Minutos fuera de [dayMinutesRange]. */
    MINUTES_OUT_OF_RANGE,

    /** Una revisión confirmada ya cerró ese día (D-003): manda sobre el reloj, también si retrocede. */
    CLOSED,

    /** Se quiere quitar un hábito ya registrado ese día: lo registrado no se quita (D-028). */
    LOGGED,
}

/**
 * Si se puede guardar [plan] para [item] visto desde [today] (D-028).
 *
 * @param reviewed días cerrados por una revisión confirmada (como en `checkLog`).
 * @param logged el hábito ya tiene un registro activo ese día.
 */
fun checkPlan(
    item: HabitWithSchedules,
    plan: DayPlan,
    today: LocalDate,
    reviewed: Set<LocalDate> = emptySet(),
    logged: Boolean = false,
): PlanCheck = when {
    plan.localDate < today -> PlanCheck.PAST
    !isPlannableDate(plan.localDate, today) -> PlanCheck.TOO_FAR
    plan.localDate in reviewed -> PlanCheck.CLOSED
    !isDueOn(item, plan.localDate) -> PlanCheck.NOT_DUE
    plan.minutes != null && !isValidDayMinutes(item.habit, plan.minutes) -> PlanCheck.MINUTES_OUT_OF_RANGE
    plan.skipped && logged -> PlanCheck.LOGGED
    else -> PlanCheck.OK
}

/**
 * Plan que hay que guardar al registrar un hábito (D-028): si estaba quitado de hoy, vuelve
 * (`skipped = false`), en la misma transacción que el registro. `null` si no hay nada que cambiar.
 */
fun planAfterLog(plan: DayPlan?): DayPlan? = plan?.takeIf { it.skipped }?.copy(skipped = false)

/**
 * Orden de agenda de un día (D-028): primero los que tienen hora efectiva, por hora (empate por el
 * orden del usuario); después los que no tienen hora, por el orden del usuario. Los cumplidos no se
 * mueven: el orden no depende de los registros.
 *
 * @param plans planes de ese día (los de otros días se ignoran por [date]).
 */
fun agendaOrder(items: Collection<HabitWithSchedules>, plans: Collection<DayPlan>, date: LocalDate): List<HabitWithSchedules> {
    val byHabit = plans.filter { it.localDate == date }.associateBy { it.habitId }
    val time = { item: HabitWithSchedules -> effectiveTime(item.habit, byHabit[item.habit.id]) }
    val timedFirst = compareBy<HabitWithSchedules> { time(it) == null }.thenBy { time(it) }.then(habitOrder)
    return items.sortedWith(timedFirst)
}

/** Si [date] pide planificarse (D-028): tiene al menos un hábito que toca y aún no está en [plannedDates]. */
fun needsPlan(date: LocalDate, dueHabits: Collection<HabitWithSchedules>, plannedDates: Set<LocalDate>): Boolean =
    dueHabits.isNotEmpty() && date !in plannedDates

/** Cuántos días planificados se recuerdan como mucho: hoy y mañana. */
const val PLANNED_DATES_MAX = 2

/**
 * Días planificados tras confirmar el plan de [date] visto desde [today]: se añade [date] y solo se
 * conservan los planificables, hoy y mañana ([isPlannableDate]): como mucho [PLANNED_DATES_MAX]. Si el
 * reloj retrocede, los días que quedan más allá de mañana se olvidan y hoy no se pierde.
 */
fun plannedDatesAfter(current: Set<LocalDate>, date: LocalDate, today: LocalDate): Set<LocalDate> =
    (current + date).filter { isPlannableDate(it, today) }.toSet()

/** Si [plan] quita el hábito de ese día («Quitados de hoy», D-028). */
fun isSkipped(plan: DayPlan?): Boolean = plan?.skipped == true

/** Si ese día [habit] tiene otra hora que la suya por defecto (la fila la pinta en blanco). */
fun isTimeChanged(habit: Habit, plan: DayPlan?): Boolean = effectiveTime(habit, plan) != habit.startTime

/** Si ese día [habit] tiene otros minutos que los suyos (la fila dice `30 min hoy`). */
fun isMinutesChanged(habit: Habit, plan: DayPlan?): Boolean = effectiveMinutes(habit, plan) != habit.minutes

/**
 * [plan] con la hora [time] para ese día (D-028). `null` = «Sin hora»: si el hábito tiene hora por
 * defecto, el día la quita (`clearTime`). Elegir la hora del hábito vuelve a «sin cambio».
 */
fun planWithTime(plan: DayPlan, habit: Habit, time: LocalTime?): DayPlan = when {
    time == null -> plan.copy(startTime = null, clearTime = habit.startTime != null)
    time == habit.startTime -> plan.copy(startTime = null, clearTime = false)
    else -> plan.copy(startTime = time, clearTime = false)
}

/**
 * [plan] con [minutes] para ese día (D-028). Los del hábito vuelven a «sin cambio» (`null`). El
 * límite ([dayMinutesRange]) lo revalida `checkPlan` al guardar.
 */
fun planWithMinutes(plan: DayPlan, habit: Habit, minutes: Int): DayPlan = plan.copy(minutes = minutes.takeIf { it != habit.minutes })

/**
 * Avisos de hábito que sonarán en [date] (D-028, D-029): hábitos que tocan ese día, con hora
 * efectiva, no quitados y aún sin registrar. 0 si los avisos de hábitos están apagados.
 */
fun habitAlarmCount(
    items: Collection<HabitWithSchedules>,
    plans: Collection<DayPlan>,
    logs: Collection<HabitLog>,
    date: LocalDate,
    alarmsEnabled: Boolean,
): Int {
    if (!alarmsEnabled) return 0
    val byHabit = plans.filter { it.localDate == date }.associateBy { it.habitId }
    val logged = logs.filter { it.localDate == date }.map { it.habitId }.toSet()
    return dueOn(items, date).count { item ->
        val plan = byHabit[item.habit.id]
        effectiveTime(item.habit, plan) != null && !isSkipped(plan) && item.habit.id !in logged
    }
}

/**
 * Si Hoy ofrece `Planifica mañana ›` (D-028): desde la hora del aviso de la noche ([eveningTime]),
 * si mañana ([tomorrow]) tiene hábitos y aún no está planificado.
 */
fun offersPlanTomorrow(
    now: LocalTime,
    eveningTime: LocalTime,
    tomorrow: LocalDate,
    items: Collection<HabitWithSchedules>,
    plannedDates: Set<LocalDate>,
): Boolean = now >= eveningTime && needsPlan(tomorrow, dueOn(items, tomorrow), plannedDates)

/**
 * Lo que un día tiene para [habit] según su [plan] (D-028), listo para los controles del plan y de
 * «Solo hoy»: hora y minutos efectivos, si cambian respecto al hábito, los minutos admitidos y si
 * está quitado.
 */
data class DaySetting(
    val time: LocalTime?,
    val timeChanged: Boolean,
    val minutes: Int,
    val minutesChanged: Boolean,
    val minutesOptions: List<Int>,
    val skipped: Boolean,
)

/** [DaySetting] de [habit] con [plan] (`null` = sin plan ese día). */
fun daySetting(habit: Habit, plan: DayPlan?): DaySetting = DaySetting(
    time = effectiveTime(habit, plan),
    timeChanged = isTimeChanged(habit, plan),
    minutes = effectiveMinutes(habit, plan),
    minutesChanged = isMinutesChanged(habit, plan),
    minutesOptions = dayMinutesRange(habit).toList(),
    skipped = isSkipped(plan),
)
