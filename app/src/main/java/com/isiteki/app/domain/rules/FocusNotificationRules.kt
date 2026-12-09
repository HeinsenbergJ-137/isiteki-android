package com.isiteki.app.domain.rules

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

// Notificación fijada del enfoque (D-032, etapa 2). Funciones puras: qué dice la notificación y
// cuándo termina en el reloj real. La cuenta atrás la lleva el sistema (cronómetro), no la app.

/** Texto del aviso de fin: sustituye a la notificación fijada al cumplirse el tiempo. */
const val FOCUS_END_TEXT = "Tiempo cumplido. ¿Lo marcas?"

/** Tras este rato desde el final, volver a mostrar el aviso de fin ya no suena (se ve en silencio). */
const val FOCUS_END_SOUND_GRACE_MS = 60_000L

private const val MINUTE_MS = 60_000L
private const val SECOND_MS = 1_000L

/**
 * Lo que muestra la notificación fijada.
 *
 * @property text `Enfoque · termina a las 07:45` o `En pausa · quedan 24 min`.
 * @property realEndsAtMillis fin en el reloj real (sin fecha simulada, D-019): el cronómetro del
 *   sistema y la alarma de fin lo usan.
 * @property progress segundos ya corridos, de 0 a [progressMax] (barra de la actualización en vivo).
 * @property shortText texto del chip de la barra de estado (Android 16+): solo en pausa (`24 min`);
 *   corriendo, el chip muestra el cronómetro del sistema, que nunca se queda viejo.
 */
data class FocusNotificationView(
    val title: String,
    val text: String,
    val paused: Boolean,
    val realEndsAtMillis: Long,
    val progress: Int,
    val progressMax: Int,
    val shortText: String?,
)

/** Minutos que faltan en [now], redondeados hacia arriba (como las horas que faltan) y al menos 1. */
fun focusRemainingMinutes(session: FocusSession, now: Long): Int =
    ((session.remaining(now) + MINUTE_MS - 1) / MINUTE_MS).toInt().coerceAtLeast(1)

/**
 * Notificación fijada de [session] (hábito [title]) en [now], con la zona [zone] para la hora de fin
 * y [offsetDays] días de fecha simulada (0 con los datos reales) para pasar el fin al reloj real.
 */
fun focusNotificationView(session: FocusSession, title: String, now: Long, zone: TimeZone, offsetDays: Int = 0): FocusNotificationView {
    val endsAt = session.endsAt(now)
    val minutes = focusRemainingMinutes(session, now)
    val text = if (session.isPaused) "En pausa · quedan $minutes min" else "Enfoque · termina a las ${clockOf(endsAt, zone)}"
    return FocusNotificationView(
        title = title,
        text = text,
        paused = session.isPaused,
        realEndsAtMillis = realMillis(endsAt, zone, offsetDays),
        progress = (session.elapsed(now) / SECOND_MS).toInt(),
        progressMax = (session.plannedMinutes * MINUTE_MS / SECOND_MS).toInt(),
        shortText = if (session.isPaused) "$minutes min" else null,
    )
}

/** Instante [millis] de la línea de tiempo del modo pasado al reloj real: [offsetDays] días atrás, misma hora local. */
fun realMillis(millis: Long, zone: TimeZone, offsetDays: Int): Long =
    shiftDays(Instant.fromEpochMilliseconds(millis), -offsetDays, zone).toEpochMilliseconds()

/**
 * Si el aviso de fin de [session] debe sonar al mostrarse en [now]: solo si el tiempo se acaba de
 * cumplir. Al reabrir la app mucho después se vuelve a mostrar, pero en silencio.
 */
fun shouldSoundFocusEnd(session: FocusSession, now: Long): Boolean =
    session.isFinished(now) && !session.isPaused && now - session.endsAt(now) < FOCUS_END_SOUND_GRACE_MS

/**
 * Si una alarma de fin programada para [scheduledEndsAt] sigue valiendo para [session] en [now]: la
 * misma sesión (sin pausa ni `+5 MIN` después) y el tiempo ya cumplido.
 */
fun isCurrentFocusEnd(session: FocusSession?, habitId: String, scheduledEndsAt: Long, now: Long): Boolean =
    session != null &&
        session.habitId == habitId &&
        !session.isPaused &&
        session.endsAt(now) == scheduledEndsAt &&
        session.isFinished(now)

/**
 * Aviso cuando `HECHO` no puede registrar la sesión (D-016): el día de la sesión ya no admite marcas.
 * Lo usan la pantalla de enfoque y la notificación.
 */
fun focusLogNotice(reason: LogCheck): String = when (reason) {
    LogCheck.OUT_OF_WINDOW -> "Ese día ya está cerrado."
    LogCheck.DAY_CLOSED_BY_REVIEW -> "Ese día ya lo cerraste en la revisión."
    LogCheck.NOT_SCHEDULED -> "Ese hábito no tocaba ese día."
    LogCheck.FUTURE -> "Ese día aún no ha llegado."
    LogCheck.OK -> ""
}

private fun clockOf(millis: Long, zone: TimeZone): String {
    val time = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone).time
    return "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
}
