package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.RemoteTask

// Cuentas y sincronización de tareas (D-044, Fase 11). Funciones puras: quién gana cuando la misma
// tarea cambió en el móvil y en la nube, y qué se acepta como correo y como código.

/** Tareas que baja la nube en cada página. */
const val SYNC_PAGE_SIZE = 500

/** Cómo está una tarea en el móvil cuando llega su versión de la nube. */
data class LocalSyncState(val updatedAtMillis: Long, val pending: Boolean, val isDeleted: Boolean)

/** Qué hacer con una tarea que llega de la nube. */
enum class MergeDecision { APPLY, KEEP_LOCAL }

/**
 * Regla de conflicto por tarea (D-041, D-044):
 * - nueva en el móvil: se aplica;
 * - un borrado gana siempre: uno local no se revive y uno de la nube se aplica;
 * - un cambio local aún sin subir y más reciente que el de la nube se conserva (se subirá después);
 * - si no, manda la nube.
 */
fun mergeRemote(local: LocalSyncState?, remote: RemoteTask): MergeDecision = when {
    local == null -> MergeDecision.APPLY
    local.isDeleted -> MergeDecision.KEEP_LOCAL
    remote.isDeleted -> MergeDecision.APPLY
    local.pending && local.updatedAtMillis > remote.updatedAtMillis -> MergeDecision.KEEP_LOCAL
    else -> MergeDecision.APPLY
}

/** `updated_at` de una escritura local: el reloj, pero siempre posterior a la versión [previous] que cambia. */
fun nextTaskVersion(now: Long, previous: Long): Long = maxOf(now, if (previous == Long.MAX_VALUE) previous else previous + 1)

/** Revisión desde la que seguir bajando: la mayor de [rows], o [since] si no trajo ninguna. */
fun nextCursor(since: Long, rows: List<RemoteTask>): Long = maxOf(since, rows.maxOfOrNull { it.revision ?: since } ?: since)

/** Correo tal como se envía: sin espacios y en minúsculas. */
fun emailInput(raw: String): String = raw.trim().lowercase().take(EMAIL_MAX)

const val EMAIL_MAX = 254

fun isValidEmail(email: String): Boolean = email.length <= EMAIL_MAX && EMAIL_REGEX.matches(email)

private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

/** Código del correo: solo cifras, de 6 a 10 (lo que permite Supabase). */
fun otpInput(raw: String): String = raw.filter(Char::isDigit).take(OTP_MAX)

fun isValidOtp(code: String): Boolean = code.length in OTP_MIN..OTP_MAX

const val OTP_MIN = 6
const val OTP_MAX = 10
