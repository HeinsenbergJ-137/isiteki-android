package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.model.Task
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

/**
 * Qué avisa: la hora de un hábito, la mañana (revisión y plan), la noche (día sin nada cumplido) o la
 * hora de una tarea suelta (D-041).
 */
enum class ReminderKind { HABIT, MORNING, EVENING, TASK }

/** Pantalla que abre el aviso al tocarlo. */
enum class ReminderTarget { TODAY, REVIEW, PLAN, TASKS }

/**
 * Un aviso programable (D-029).
 *
 * @param id estable: el mismo aviso calculado dos veces tiene el mismo id (`habit|<id>|<día>`,
 * `morning|<día>`, `evening|<día>`, `task|<id>|<día>`). De él sale el código de la alarma.
 * @param at instante en que suena (en la línea de tiempo de [upcomingReminders]: con fecha simulada, la simulada).
 * @param date día local al que pertenece.
 * @param time hora local a la que suena.
 * @param minutes minutos efectivos del hábito ese día (solo [ReminderKind.HABIT]).
 * @param alarm suena como alarma (D-042): solo un hábito o una tarea que lo pidan.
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
    val taskId: String? = null,
    val alarm: Boolean = false,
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
    val tasks: Collection<Task> = emptyList(),
)

/** Horizonte de los avisos programados: las próximas 36 h (D-029). */
const val REMINDER_WINDOW_HOURS = 36

fun habitReminderId(habitId: String, date: LocalDate): String = "habit|$habitId|$date"

fun morningReminderId(date: LocalDate): String = "morning|$date"

fun eveningReminderId(date: LocalDate): String = "evening|$date"

/**
 * Avisos de las próximas [REMINDER_WINDOW_HOURS] horas desde [now] (D-029), ordenados por instante.
 * Con fecha simulada (modo prueba, D-019), [now] es el instante simulado.
 */
fun upcomingReminders(now: Instant, zone: TimeZone, input: ReminderInput): List<Reminder> =
    remindersBetween(now, now + REMINDER_WINDOW_HOURS.hours, zone, input)

/**
 * Avisos con instante en (`from`, `to`], ordenados por instante. En la hora repetida del cambio de hora
 * (O-006), cada aviso toma antes su primera ocurrencia posterior a [from] ([nextOccurrence]): una tarea o
 * un hábito de las 02:30 creado entre las primeras y las segundas 02:30 avisa en las segundas. Si sigue
 * pendiente, las segundas 02:30 vuelven a avisar: las dos son la misma hora del reloj.
 */
fun remindersBetween(from: Instant, to: Instant, zone: TimeZone, input: ReminderInput): List<Reminder> {
    val first = from.toLocalDateTime(zone).date
    val last = to.toLocalDateTime(zone).date
    return generateSequence(first) { it.plus(1, DateTimeUnit.DAY) }
        .takeWhile { it <= last }
        .flatMap { remindersOn(it, zone, input) }
        .map { it.copy(at = nextOccurrence(it.date, it.time, zone, from) ?: it.at) }
        .filter { it.at > from && it.at <= to }
        .sortedWith(compareBy({ it.at }, { it.id }))
        .toList()
}

/**
 * Todos los avisos de [date], sin mirar la hora actual: los de hábito ([habitRemindersOn]), el de la
 * mañana ([morningReminderOn]), el de la noche ([eveningReminderOn]) y los de tarea ([taskRemindersOn]).
 * Un día cerrado por una revisión no avisa de nada, tampoco de tareas (D-029). Al sonar, una alarma se
 * comprueba contra esta lista: si su id ya no está (hábito registrado, revisión hecha), no se muestra.
 */
fun remindersOn(date: LocalDate, zone: TimeZone, input: ReminderInput): List<Reminder> {
    if (input.profile == null || isClosedByReview(date, input)) return emptyList()
    return habitRemindersOn(date, zone, input) +
        listOfNotNull(morningReminderOn(date, zone, input), eveningReminderOn(date, zone, input)) +
        taskRemindersOn(date, zone, input.tasks)
}

/**
 * Si una revisión confirmada ya cerró [date] (D-003): ese día no avisa de nada, aunque el reloj
 * retroceda (zona horaria o fecha simulada), porque `HECHO` sería rechazado.
 */
fun isClosedByReview(date: LocalDate, input: ReminderInput): Boolean = input.reviews.any { it.reviewedDate == date }

/**
 * Avisos de hábito de [date] (D-028, D-029): uno a la hora efectiva de cada hábito que toca ese día
 * (con sus valores de ese día, también un pendiente que empieza entonces, D-031, y su plan encima),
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
            alarm = item.habit.alarm,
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
 * de ayer o el plan de hoy. Texto con el tono del día ([morningReminderText], D-036). Abre la revisión si está pendiente (y de ahí pasa al plan) o, si no, el plan.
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
        title = morningReminderText(toneOn(date, input), lifeWeekOf(profile, date)),
        target = if (reviewPending) ReminderTarget.REVIEW else ReminderTarget.PLAN,
    )
}

/**
 * Aviso de la noche de [date], a la hora nocturna (D-029): solo si aún no hay nada registrado ese día
 * y queda un compromiso pendiente ([hasPendingCommitment]). Un día sin compromisos es neutro (D-004):
 * no avisa, tampoco para invitar a un extra. Texto con el tono del día ([eveningReminderText], D-036).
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
        title = eveningText(date, input),
    )
}

/** Tono de los avisos de [date] (D-036): sereno si lo está ese día (D-037); si no, el del modo duro. */
fun toneOn(date: LocalDate, input: ReminderInput): Tone = toneFor(input.settings.hardMode, isSerene(input.reviews, date))

/** Texto del aviso de la noche de [date] con su tono, la racha que salva y el pendiente más corto. */
private fun eveningText(date: LocalDate, input: ReminderInput): String {
    val tone = toneOn(date, input)
    val streak = computeProgress(input.habits.toList(), input.logs.toList(), input.reviews.toList(), date).streak.current
    val smallest = if (tone == Tone.SERENE) sereneStartHabit(input.habits, input.logs, input.plans, date)?.habit?.title else null
    return eveningReminderText(tone, streak, smallest)
}

/**
 * Si [date] tiene un compromiso pendiente (D-029, decisión de Jesús del 2026-12-09): un hábito de días
 * fijos que toca ese día y no está registrado (quitado de hoy también: sigue exigido), o un semanal
 * activo cuyo objetivo exigible de la semana ([weeklyTarget], D-020) aún no está cumplido.
 */
fun hasPendingCommitment(date: LocalDate, habits: Collection<HabitWithSchedules>, logs: Collection<HabitLog>): Boolean =
    dueOn(habits, date).any { isPendingCommitment(it, logs, date) }

/**
 * Si [item], que toca en [date], es un compromiso pendiente ese día: de días fijos y sin registrar, o
 * semanal con su objetivo exigible de la semana aún sin cumplir y sin registro ese día.
 */
fun isPendingCommitment(item: HabitWithSchedules, logs: Collection<HabitLog>, date: LocalDate): Boolean {
    val loggedToday = logs.any { it.habitId == item.habit.id && it.localDate == date }
    return if (isScheduled(item, date)) !loggedToday else !loggedToday && weeklyProgress(item, logs, date)?.isMet == false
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

internal fun instantOf(date: LocalDate, time: LocalTime, zone: TimeZone): Instant = LocalDateTime(date, time).toInstant(zone)

internal fun clockText(time: LocalTime): String = "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
