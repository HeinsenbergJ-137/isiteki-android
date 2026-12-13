package com.isiteki.app.domain.rules

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

// Alarmas fuertes (D-042, Fase 10). Un hábito o una tarea con hora eligen cómo suena su aviso:
// `AVISO` (la notificación de siempre, D-029) o `ALARMA` (sonido de alarma en bucle, que también suena
// con el móvil en silencio, y pantalla completa). Funciones puras: el sistema solo pinta lo que dicen.

/** Minutos que suena una alarma como mucho: después se calla y queda en la bandeja, sin sonido. */
const val ALARM_RING_MINUTES = 3

/**
 * Tope de seguridad de una alarma en la bandeja: si el silenciado de los `ALARM_RING_MINUTES` no
 * llega (el sistema lo retrasa), la notificación sonora caduca sola a los 5 min.
 */
const val ALARM_HARD_STOP_MINUTES = 5

/**
 * Minutos tras los que caduca la notificación sonora de una alarma (D-042, O-015.17). Con «Avisos
 * puntuales», el silenciado llega a los `ALARM_RING_MINUTES` y la caducidad es solo un tope de
 * seguridad ([ALARM_HARD_STOP_MINUTES]); sin ellos, el silenciado es inexacto y puede llegar tarde,
 * así que la notificación caduca a los `ALARM_RING_MINUTES`: nunca suena más de 3 min.
 */
fun alarmTimeoutMinutes(canScheduleExact: Boolean): Int = if (canScheduleExact) ALARM_HARD_STOP_MINUTES else ALARM_RING_MINUTES

/** Rótulo de la pantalla de alarma. */
const val ALARM_LABEL = "// ALARMA"

/** Cómo suena el aviso de un hábito o de una tarea (D-042). */
enum class AlertStyle(val label: String) { NOTICE("AVISO"), ALARM("ALARMA") }

fun alertStyleOf(alarm: Boolean): AlertStyle = if (alarm) AlertStyle.ALARM else AlertStyle.NOTICE

/**
 * Si [reminder] se muestra como alarma: solo un hábito o una tarea que lo pidan, y nunca la
 * notificación que dice `Ya no se puede aplazar hoy.` ([snoozeRefused]), que ya no avisa de nada nuevo.
 * La mañana y la noche son siempre avisos normales.
 */
fun ringsAsAlarm(reminder: Reminder, snoozeRefused: Boolean = false): Boolean =
    reminder.alarm && !snoozeRefused && (reminder.kind == ReminderKind.HABIT || reminder.kind == ReminderKind.TASK)

/** Alarma que se guarda para una tarea: sin hora no hay aviso, así que tampoco alarma. */
fun taskAlarm(dueTime: LocalTime?, alarm: Boolean): Boolean = alarm && dueTime != null

/** Marca de una fila con alarma, junto a su hora: `07:00 · ALARMA`. */
fun withAlarmLabel(time: String?, alarm: Boolean): String? = when {
    time == null -> null
    alarm -> "$time · ${AlertStyle.ALARM.label}"
    else -> time
}

/**
 * Hora vigente de cada aviso con hora ya mostrado ([shownIds], de hábito o de tarea): los que siguen
 * en `remindersOn` de su día. Una notificación que no esté aquí, o con otra hora, ya no vale (el hábito
 * se registró o se archivó, la tarea se hizo o se movió, el día se cerró o cambió el modo de datos) y
 * se retira de la bandeja, también si es una alarma sonando (D-041, D-042).
 */
fun liveShownReminders(shownIds: Collection<String>, zone: TimeZone, input: ReminderInput): Map<String, LocalTime> =
    shownIds.mapNotNull { id -> runCatching { LocalDate.parse(id.substringAfterLast('|')) }.getOrNull() }
        .toSet()
        .flatMap { date -> remindersOn(date, zone, input) }
        .filter { (it.kind == ReminderKind.HABIT || it.kind == ReminderKind.TASK) && it.id in shownIds }
        .associate { it.id to it.time }
