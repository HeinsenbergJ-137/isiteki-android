package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.model.Profile
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

// Avisos y alarmas (D-029). Funciones puras: el «ahora» y la zona horaria los da quien llama.
// Un aviso se decide por día local (D-001): su instante sale de la hora local en la zona vigente, así
// que un cambio de zona mueve el instante pero no la hora que ves.

/** Qué avisa: la hora de un hábito, la mañana (revisión y plan) o la noche (día sin nada cumplido). */
enum class ReminderKind { HABIT, MORNING, EVENING }

/** Pantalla que abre el aviso al tocarlo. */
enum class ReminderTarget { TODAY, REVIEW, PLAN }

/**
 * Un aviso programable (D-029).
 *
 * @param id estable: el mismo aviso calculado dos veces tiene el mismo id (`habit|<id>|<día>`,
 * `morning|<día>`, `evening|<día>`). De él sale el código de la alarma.
 * @param at instante en que suena (en la línea de tiempo de [upcomingReminders]: con fecha simulada, la simulada).
 * @param date día local al que pertenece.
 * @param time hora local a la que suena.
 * @param minutes minutos efectivos del hábito ese día (solo [ReminderKind.HABIT]).
 */
data class Reminder(
    val id: String,
    val at: Instant,
    val kind: ReminderKind,
    val date: LocalDate,
    val time: LocalTime,
    val title: String,
    val text: String? = null,
    val habitId: String? = null,
    val minutes: Int? = null,
    val target: ReminderTarget = ReminderTarget.TODAY,
)

/** Interruptores y horas de Ajustes que deciden los avisos (ajustes locales, D-018). */
data class ReminderSettings(
    val habitAlarms: Boolean = true,
    val morning: Boolean = true,
    val evening: Boolean = true,
    val eveningTime: LocalTime = DEFAULT_EVENING_TIME,
    val hardMode: Boolean = true,
    val plannedDates: Set<LocalDate> = emptySet(),
)

/** Todo lo que decide los avisos. Sin perfil (antes del onboarding) no hay ninguno. */
data class ReminderInput(
    val profile: Profile?,
    val habits: Collection<HabitWithSchedules>,
    val plans: Collection<DayPlan>,
    val logs: Collection<HabitLog>,
    val reviews: Collection<MorningReview>,
    val settings: ReminderSettings,
)

/** Horizonte de los avisos programados: las próximas 36 h (D-029). */
const val REMINDER_WINDOW_HOURS = 36

/** Minutos que suma `+10 MIN` a la hora del hábito. */
const val SNOOZE_MINUTES = 10

/** Hora más tardía a la que `+10 MIN` puede mover un hábito: el día no se pasa a mañana. */
val SNOOZE_LATEST: LocalTime = LocalTime(23, 50)

/** Texto del aviso de la mañana. */
const val MORNING_REMINDER_TEXT = "Revisión de ayer y plan de hoy · 1 min"

fun habitReminderId(habitId: String, date: LocalDate): String = "habit|$habitId|$date"

fun morningReminderId(date: LocalDate): String = "morning|$date"

fun eveningReminderId(date: LocalDate): String = "evening|$date"

/**
 * Avisos de las próximas [REMINDER_WINDOW_HOURS] horas desde [now] (D-029), ordenados por instante.
 * Con fecha simulada (modo prueba, D-019), [now] es el instante simulado.
 */
fun upcomingReminders(now: Instant, zone: TimeZone, input: ReminderInput): List<Reminder> =
    remindersBetween(now, now + REMINDER_WINDOW_HOURS.hours, zone, input)

/** Avisos con instante en (`from`, `to`], ordenados por instante. */
fun remindersBetween(from: Instant, to: Instant, zone: TimeZone, input: ReminderInput): List<Reminder> {
    val first = from.toLocalDateTime(zone).date
    val last = to.toLocalDateTime(zone).date
    return generateSequence(first) { it.plus(1, DateTimeUnit.DAY) }
        .takeWhile { it <= last }
        .flatMap { remindersOn(it, zone, input) }
        .filter { it.at > from && it.at <= to }
        .sortedWith(compareBy({ it.at }, { it.id }))
        .toList()
}

/**
 * Todos los avisos de [date], sin mirar la hora actual: los de hábito ([habitRemindersOn]), el de la
 * mañana ([morningReminderOn]) y el de la noche ([eveningReminderOn]). Al sonar, una alarma se
 * comprueba contra esta lista: si su id ya no está (hábito registrado, revisión hecha), no se muestra.
 */
fun remindersOn(date: LocalDate, zone: TimeZone, input: ReminderInput): List<Reminder> {
    if (input.profile == null || isClosedByReview(date, input)) return emptyList()
    return habitRemindersOn(date, zone, input) + listOfNotNull(morningReminderOn(date, zone, input), eveningReminderOn(date, zone, input))
}

/**
 * Si una revisión confirmada ya cerró [date] (D-003): ese día no avisa de nada, aunque el reloj
 * retroceda (zona horaria o fecha simulada), porque `HECHO` sería rechazado.
 */
fun isClosedByReview(date: LocalDate, input: ReminderInput): Boolean = input.reviews.any { it.reviewedDate == date }

/**
 * Avisos de hábito de [date] (D-028, D-029): uno a la hora efectiva de cada hábito que toca ese día,
 * no está quitado y aún no está registrado. Ninguno si `Avisos de hábitos` está apagado o si el día
 * ya está cerrado por una revisión ([isClosedByReview]). Son los
 * mismos que cuenta [habitAlarmCount] (los aún futuros).
 */
fun habitRemindersOn(date: LocalDate, zone: TimeZone, input: ReminderInput): List<Reminder> {
    if (!input.settings.habitAlarms || isClosedByReview(date, input)) return emptyList()
    val plans = input.plans.filter { it.localDate == date }.associateBy { it.habitId }
    val logged = input.logs.filter { it.localDate == date }.map { it.habitId }.toSet()
    return dueOn(input.habits, date).mapNotNull { item ->
        val plan = plans[item.habit.id]
        val time = effectiveTime(item.habit, plan)
        if (time == null || isSkipped(plan) || item.habit.id in logged) return@mapNotNull null
        val minutes = effectiveMinutes(item.habit, plan)
        Reminder(
            id = habitReminderId(item.habit.id, date),
            at = instantOf(date, time, zone),
            kind = ReminderKind.HABIT,
            date = date,
            time = time,
            title = habitReminderTitle(item.habit.title, time),
            text = habitReminderText(minutes),
            habitId = item.habit.id,
            minutes = minutes,
        )
    }
}

/**
 * Avisos de hábito de [date] que aún sonarán vistos desde [now] (D-028, D-029): el `N avisos` de
 * `LISTO`. Mismo criterio que el programador: [habitRemindersOn] con instante en la zona vigente y
 * posterior a [now]. Un hábito de las 07:00 planificado a las 18:00 ya no cuenta.
 */
fun habitAlarmCount(date: LocalDate, now: Instant, zone: TimeZone, input: ReminderInput): Int =
    habitRemindersOn(date, zone, input).count { it.at > now }

/**
 * Aviso de la mañana de [date], a la hora de revisión del perfil (D-029): solo si falta la revisión
 * de ayer o el plan de hoy. Abre la revisión si está pendiente (y de ahí pasa al plan) o, si no, el plan.
 */
fun morningReminderOn(date: LocalDate, zone: TimeZone, input: ReminderInput): Reminder? {
    val profile = input.profile ?: return null
    if (!input.settings.morning) return null
    val yesterday = date.previousDay()
    val reviewed = input.reviews.any { it.reviewedDate == yesterday }
    val reviewPending = reviewAvailability(yesterday, date, profile.startDate, reviewed) == ReviewAvailability.AVAILABLE
    val planPending = needsPlan(date, dueOn(input.habits, date), input.settings.plannedDates)
    if (!reviewPending && !planPending) return null
    return Reminder(
        id = morningReminderId(date),
        at = instantOf(date, profile.reviewTime, zone),
        kind = ReminderKind.MORNING,
        date = date,
        time = profile.reviewTime,
        title = MORNING_REMINDER_TEXT,
        target = if (reviewPending) ReminderTarget.REVIEW else ReminderTarget.PLAN,
    )
}

/**
 * Aviso de la noche de [date], a la hora nocturna (D-029): solo si aún no hay nada registrado ese día
 * y queda un compromiso pendiente ([hasPendingCommitment]). Un día sin compromisos es neutro (D-004):
 * no avisa, tampoco para invitar a un extra.
 */
fun eveningReminderOn(date: LocalDate, zone: TimeZone, input: ReminderInput): Reminder? {
    if (input.profile == null || !input.settings.evening) return null
    if (input.logs.any { it.localDate == date }) return null
    if (!hasPendingCommitment(date, input.habits, input.logs)) return null
    val time = input.settings.eveningTime
    return Reminder(
        id = eveningReminderId(date),
        at = instantOf(date, time, zone),
        kind = ReminderKind.EVENING,
        date = date,
        time = time,
        title = eveningReminderText(input.settings.hardMode),
    )
}

/**
 * Si [date] tiene un compromiso pendiente (D-029, decisión de Jesús del 2026-12-09): un hábito de días
 * fijos que toca ese día y no está registrado (quitado de hoy también: sigue exigido), o un semanal
 * activo cuyo objetivo exigible de la semana ([weeklyTarget], D-020) aún no está cumplido.
 */
fun hasPendingCommitment(date: LocalDate, habits: Collection<HabitWithSchedules>, logs: Collection<HabitLog>): Boolean =
    dueOn(habits, date).any { item ->
        if (isScheduled(item, date)) {
            logs.none { it.habitId == item.habit.id && it.localDate == date }
        } else {
            weeklyProgress(item, logs, date)?.isMet == false
        }
    }

/** Título del aviso de un hábito: `Entrenar · 07:00`. */
fun habitReminderTitle(title: String, time: LocalTime): String = "$title · ${clockText(time)}"

/** Texto del aviso de un hábito: `45 min. Empieza ahora.` */
fun habitReminderText(minutes: Int): String = "${formatDuration(minutes.toLong())}. Empieza ahora."

/** Texto tras `HECHO` en la notificación: `Hecho. +45 min`. */
fun habitDoneText(minutes: Int): String = "Hecho. +${formatDuration(minutes.toLong())}"

/** Texto tras `HECHO` si el hábito ya estaba registrado: no se suma nada. */
const val ALREADY_LOGGED_TEXT = "Ya registrado."

/**
 * Confirmación de `HECHO` (D-029) con lo que de verdad escribió el registro: los minutos congelados
 * si lo creó ([createdMinutes]), o [ALREADY_LOGGED_TEXT] si ya existía.
 */
fun habitDoneConfirmation(createdMinutes: Int?): String = createdMinutes?.let(::habitDoneText) ?: ALREADY_LOGGED_TEXT

/** Texto del aviso de la noche: el modo duro aprieta; el normal recuerda que basta uno. */
fun eveningReminderText(hardMode: Boolean): String = if (hardMode) TODAY_NOT_COUNTING_YET else ONE_HABIT_IS_ENOUGH

/** Respuesta de `+10 MIN` cuando ya no cabe otra hora hoy (D-029). */
const val SNOOZE_TOO_LATE_TEXT = "Ya no se puede aplazar hoy."

/**
 * Hora nueva tras `+10 MIN` (D-029): [SNOOZE_MINUTES] después de la hora del hábito; si eso ya pasó
 * (el aviso llegó o se tocó tarde), [SNOOZE_MINUTES] después de [now]. Nunca después de
 * [SNOOZE_LATEST] ni hacia atrás: `null` si el tope no deja una hora posterior a [now] y a [current].
 */
fun snoozedTime(current: LocalTime, now: LocalTime): LocalTime? {
    val nowMinute = now.toSecondOfDay() / 60
    val currentMinute = current.toSecondOfDay() / 60
    val fromHabit = currentMinute + SNOOZE_MINUTES
    val wanted = if (fromHabit > nowMinute) fromHabit else nowMinute + SNOOZE_MINUTES
    val next = minOf(wanted, SNOOZE_LATEST.toSecondOfDay() / 60)
    if (next <= nowMinute || next <= currentMinute) return null
    return LocalTime(next / 60, next % 60)
}

/** Si un aviso a [time] puede ofrecer `+10 MIN`: antes de [SNOOZE_LATEST]. */
fun canSnooze(time: LocalTime): Boolean = time < SNOOZE_LATEST

/** Resultado de comprobar `+10 MIN` sobre el plan de un día. */
enum class SnoozeCheck {
    OK,

    /** Ese día el hábito no tiene hora: no hay nada que mover. */
    NO_TIME,

    /** El tope de las 23:50 no deja otra hora futura: se conserva la actual ([SNOOZE_TOO_LATE_TEXT]). */
    TOO_LATE,

    /** Ya registrado o quitado ese día: el aviso ya no toca. */
    NOT_PENDING,
}

/** Si `+10 MIN` puede mover [item] con su [plan] del día a las [now] ([snoozedTime]). */
fun snoozeCheck(item: HabitWithSchedules, plan: DayPlan?, logged: Boolean, now: LocalTime): SnoozeCheck {
    if (logged || isSkipped(plan)) return SnoozeCheck.NOT_PENDING
    val current = effectiveTime(item.habit, plan) ?: return SnoozeCheck.NO_TIME
    return if (snoozedTime(current, now) == null) SnoozeCheck.TOO_LATE else SnoozeCheck.OK
}

/**
 * Plan de [date] tras `+10 MIN` en el aviso de [item] (D-028, D-029): solo cambia la hora, a
 * [snoozedTime]; minutos y «quitado» se conservan. `null` si no hay hora o ya no cabe otra hoy.
 */
fun snoozePlan(item: HabitWithSchedules, plan: DayPlan?, date: LocalDate, now: LocalTime): DayPlan? {
    val current = effectiveTime(item.habit, plan) ?: return null
    val time = snoozedTime(current, now) ?: return null
    return planWithTime(plan ?: DayPlan(item.habit.id, date), item.habit, time)
}

/**
 * Mueve [at] [days] días de calendario en [zone], conservando la hora local. Pasa un aviso de la
 * fecha simulada (modo prueba, D-019) al reloj real para programar la alarma: `days` = −desplazamiento.
 */
fun shiftDays(at: Instant, days: Int, zone: TimeZone): Instant {
    if (days == 0) return at
    val local = at.toLocalDateTime(zone)
    return LocalDateTime(local.date.plus(days, DateTimeUnit.DAY), local.time).toInstant(zone)
}

private fun instantOf(date: LocalDate, time: LocalTime, zone: TimeZone): Instant = LocalDateTime(date, time).toInstant(zone)

private fun clockText(time: LocalTime): String = "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
