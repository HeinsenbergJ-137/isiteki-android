package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.offsetAt
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

// Tiempo de los avisos (D-029): `+10 MIN`, el instante real de una alarma (también con fecha
// simulada, D-019) y si una alarma que suena sigue siendo la vigente. Funciones puras: el «ahora» y
// la zona horaria los da quien llama.

// ---- +10 MIN ----

/** Minutos que suma `+10 MIN` a la hora del hábito. */
const val SNOOZE_MINUTES = 10

/** Hora más tardía a la que `+10 MIN` puede mover un hábito: el día no se pasa a mañana. */
val SNOOZE_LATEST: LocalTime = LocalTime(23, 50)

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

// ---- Instante real de la alarma ----

/**
 * Mueve [at] [days] días de calendario en [zone], conservando la hora local. Pasa un aviso de la
 * fecha simulada (modo prueba, D-019) al reloj real para programar la alarma: `days` = −desplazamiento.
 */
fun shiftDays(at: Instant, days: Int, zone: TimeZone): Instant {
    if (days == 0) return at
    val local = at.toLocalDateTime(zone)
    return LocalDateTime(local.date.plus(days, DateTimeUnit.DAY), local.time).toInstant(zone)
}

/**
 * Instante real en que suena la alarma de un aviso de [date] a [time] (D-019, D-029): su hora local
 * en el día real (`date − offsetDays`), con los desplazamientos UTC válidos de ese día en [zone]. Si
 * la hora se repite (cambio al horario de invierno), la primera ocurrencia posterior a [realNow]; si
 * no existe (salto de primavera), la que da la zona. `null` si ninguna es posterior a [realNow]: esa
 * alarma no se programa.
 */
fun realAlarmInstant(date: LocalDate, time: LocalTime, offsetDays: Int, zone: TimeZone, realNow: Instant): Instant? =
    nextOccurrence(date.minus(offsetDays, DateTimeUnit.DAY), time, zone, realNow)

/**
 * Instantes en que el reloj de [zone] marca [time] el día [date], en orden: dos en la hora repetida
 * (cambio al horario de invierno), uno en el resto y, si la hora no existe (salto de primavera), la
 * que da la zona.
 */
fun occurrencesOf(date: LocalDate, time: LocalTime, zone: TimeZone): List<Instant> {
    val local = LocalDateTime(date, time)
    val base = local.toInstant(zone)
    return listOf(base - 3.hours, base, base + 3.hours)
        .map { zone.offsetAt(it) }
        .distinct()
        .map { local.toInstant(it) }
        .filter { it.toLocalDateTime(zone) == local }
        .ifEmpty { listOf(base) }
        .distinct()
        .sorted()
}

/** La primera ocurrencia de [time] el día [date] posterior a [after] ([occurrencesOf]); `null` si ya pasaron todas. */
fun nextOccurrence(date: LocalDate, time: LocalTime, zone: TimeZone, after: Instant): Instant? =
    occurrencesOf(date, time, zone).firstOrNull { it > after }

// ---- Entrega de una alarma ----

/** Hasta cuánto después de su instante se acepta una alarma: una en ventana llega hasta 10 min tarde. */
val DELIVERY_LATE_TOLERANCE = 15.minutes

/** Cuánto antes de su instante se acepta una alarma (redondeos del sistema). */
val DELIVERY_EARLY_TOLERANCE = 1.minutes

/**
 * Si una alarma programada para [scheduledAt] que suena a las [now] sigue siendo el aviso vigente
 * [current] (D-029): mismo instante (no se movió el hábito después de programarla) y [now] dentro de
 * la tolerancia. Una alarma antigua o de otro día no se muestra.
 */
fun isCurrentDelivery(scheduledAt: Instant, current: Reminder?, now: Instant): Boolean =
    current != null &&
        current.at == scheduledAt &&
        now >= scheduledAt - DELIVERY_EARLY_TOLERANCE &&
        now <= scheduledAt + DELIVERY_LATE_TOLERANCE
