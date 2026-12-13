package com.isiteki.app.domain.rules

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

// Alarmas fuertes tras reiniciar (O-008). Hasta el primer desbloqueo, Android no deja leer la base ni los
// ajustes (almacenamiento cifrado por credenciales) y `BOOT_COMPLETED` no llega. Por eso cada alarma
// fuerte programada (D-042) guarda una copia mínima en el almacenamiento protegido del dispositivo:
// con `LOCKED_BOOT_COMPLETED` se vuelve a armar y, si suena con el móvil aún bloqueado, se muestra con
// lo guardado. Solo se guardan alarmas fuertes, nunca avisos normales: es lo mínimo legible antes de
// desbloquear.

/**
 * Copia de una alarma fuerte programada.
 *
 * @param at instante del aviso en la línea de tiempo de su modo (el `EXTRA_AT` de la alarma).
 * @param trigger instante real en que suena.
 */
data class BootAlarm(
    val id: String,
    val date: LocalDate,
    val at: Instant,
    val trigger: Instant,
    val mode: String,
    val title: String,
    val text: String,
)

private const val SEPARATOR = '\u001F'

/** Texto en una línea para guardarlo (el separador no puede aparecer en ningún campo). */
fun encodeBootAlarm(alarm: BootAlarm): String = listOf(
    alarm.id,
    alarm.date.toString(),
    alarm.at.toEpochMilliseconds().toString(),
    alarm.trigger.toEpochMilliseconds().toString(),
    alarm.mode,
    alarm.title,
    alarm.text,
).joinToString(SEPARATOR.toString()) { it.replace(SEPARATOR, ' ') }

/** Lo contrario de [encodeBootAlarm]; `null` si el texto está dañado o es de otra versión. */
fun decodeBootAlarm(text: String): BootAlarm? {
    val parts = text.split(SEPARATOR)
    if (parts.size != 7) return null
    return runCatching {
        BootAlarm(
            id = parts[0],
            date = LocalDate.parse(parts[1]),
            at = Instant.fromEpochMilliseconds(parts[2].toLong()),
            trigger = Instant.fromEpochMilliseconds(parts[3].toLong()),
            mode = parts[4],
            title = parts[5],
            text = parts[6],
        )
    }.getOrNull()
}

/**
 * Las alarmas que se vuelven a armar al arrancar bloqueado, por instante: las que aún no han sonado. Una
 * que debía sonar con el móvil apagado se da por perdida, como cualquier aviso pasado (D-029).
 */
fun bootAlarmsToArm(alarms: Collection<BootAlarm>, realNow: Instant): List<BootAlarm> =
    alarms.filter { it.trigger > realNow }.sortedWith(compareBy({ it.trigger }, { it.id }))

/**
 * Si una alarma armada al arrancar sigue valiendo cuando suena con el móvil aún bloqueado: como la
 * entrega normal ([isCurrentDelivery]), solo dentro de [DELIVERY_LATE_TOLERANCE] tras su instante.
 */
fun isLockedDeliveryOnTime(alarm: BootAlarm, realNow: Instant): Boolean =
    realNow >= alarm.trigger - DELIVERY_EARLY_TOLERANCE && realNow <= alarm.trigger + DELIVERY_LATE_TOLERANCE

/** Cuánto suena como mucho una alarma mostrada con el móvil bloqueado (no se puede programar el silenciado). */
val LOCKED_ALARM_TIMEOUT = ALARM_RING_MINUTES.minutes
