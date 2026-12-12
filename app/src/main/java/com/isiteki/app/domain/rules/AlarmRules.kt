package com.isiteki.app.domain.rules

import kotlinx.datetime.LocalTime

// Alarmas fuertes (D-042, Fase 10). Un hábito o una tarea con hora eligen cómo suena su aviso:
// `AVISO` (la notificación de siempre, D-029) o `ALARMA` (sonido de alarma en bucle, que también suena
// con el móvil en silencio, y pantalla completa). Funciones puras: el sistema solo pinta lo que dicen.

/** Minutos que suena una alarma como mucho: después se calla y queda en la bandeja, sin sonido. */
const val ALARM_RING_MINUTES = 3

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
