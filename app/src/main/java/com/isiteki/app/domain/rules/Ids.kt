package com.isiteki.app.domain.rules

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

// Identificadores generados en el cliente (D-001).
// - Perfiles y hábitos: UUIDv4 aleatorio, salvo las altas de «Prepara el mes» (UUIDv5 del formulario,
//   para que un reintento de `LISTO` no cree el hábito dos veces, D-031).
// - Registros, planes de un día, revisiones y versiones de programación: UUIDv5 determinista a partir de su
//   clave natural, para que marcar el mismo hábito el mismo día en dos dispositivos produzca
//   el mismo id y la sincronización futura no cree duplicados.

/** Espacio de nombres propio de Isiteki para los UUIDv5. */
private val IsitekiNamespace: UUID = UUID.fromString("6f1d8c2a-4b3e-4f8a-9c1d-2e5b7a9f0c13")

fun randomId(): String = UUID.randomUUID().toString()

/** Id del registro de [habitId] en [date]. */
fun logId(habitId: String, date: LocalDate): String = uuidV5("log|$habitId|$date")

/** Id de la revisión de [reviewedDate] del perfil [profileId]. */
fun reviewId(profileId: String, reviewedDate: LocalDate): String = uuidV5("review|$profileId|$reviewedDate")

/** Id del plan de [habitId] en [date] (D-028): determinista, como el del registro. */
fun dayPlanId(habitId: String, date: LocalDate): String = uuidV5("plan|$habitId|$date")

/** Id de la versión de programación de [habitId] que empieza en [effectiveFrom]. */
fun scheduleId(habitId: String, effectiveFrom: LocalDate): String = uuidV5("schedule|$habitId|$effectiveFrom")

/**
 * Id del hábito nuevo número [index] de «Prepara el mes» de [month], abierto sobre la versión
 * [openedPreparedAt] y llamado [title] (ya normalizado): el mismo formulario da siempre el mismo id.
 */
fun prepHabitId(month: YearMonth, openedPreparedAt: Long?, index: Int, title: String): String =
    uuidV5("prep|$month|${openedPreparedAt ?: "-"}|$index|$title")

/** UUID versión 5 (SHA-1, RFC 9562) de [name] en el espacio de nombres de Isiteki. */
internal fun uuidV5(name: String): String {
    val ns = ByteBuffer.allocate(16)
        .putLong(IsitekiNamespace.mostSignificantBits)
        .putLong(IsitekiNamespace.leastSignificantBits)
        .array()
    val hash = MessageDigest.getInstance("SHA-1").run {
        update(ns)
        update(name.toByteArray(Charsets.UTF_8))
        digest()
    }
    hash[6] = ((hash[6].toInt() and 0x0f) or 0x50).toByte() // versión 5
    hash[8] = ((hash[8].toInt() and 0x3f) or 0x80).toByte() // variante RFC
    val buffer = ByteBuffer.wrap(hash, 0, 16)
    return UUID(buffer.long, buffer.long).toString()
}
