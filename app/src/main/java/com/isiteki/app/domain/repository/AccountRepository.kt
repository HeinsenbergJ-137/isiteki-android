package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Account
import com.isiteki.app.domain.model.RemoteTask
import kotlinx.coroutines.flow.Flow

// Contratos de la cuenta y la sincronización (D-044, Fase 11). La implementación con Supabase vive en
// `data/remote`; qué gana en un conflicto lo decide `SyncRules`, y quién sincroniza, `SyncTasks`.

/** Resultado de entrar con el código del correo. */
enum class AccountResult { OK, CODE_SENT, INVALID_EMAIL, INVALID_CODE, OFFLINE, NOT_CONFIGURED, FAILED }

interface AccountRepository {
    /** Si esta compilación sabe a qué proyecto de Supabase hablar. Sin él, no hay cuentas. */
    val isConfigured: Boolean

    fun observe(): Flow<Account?>

    fun current(): Account?

    /** Pide a Supabase que mande el código de acceso a [email] (crea la cuenta si no existe). */
    suspend fun sendCode(email: String): AccountResult

    /** Entra con el [code] que llegó a [email]. */
    suspend fun verify(email: String, code: String): AccountResult

    /** Sale: borra la sesión del móvil y el cursor de sincronización. Los datos locales se quedan. */
    suspend fun signOut()

    /** Token de acceso vigente (lo renueva si caducó); `null` sin sesión o sin conexión. */
    suspend fun accessToken(): String?

    /** Revisión de la nube hasta la que ya se bajó todo. */
    suspend fun syncCursor(): Long

    suspend fun setSyncCursor(revision: Long, atMillis: Long)

    /** Instante de la última sincronización completa, o `null`. */
    fun observeLastSync(): Flow<Long?>
}

/** Respuesta de la nube: el valor, o por qué no llegó. */
sealed interface Remote<out T> {
    data class Ok<T>(val value: T) : Remote<T>

    data object Offline : Remote<Nothing>

    data object Unauthorized : Remote<Nothing>

    data class Failed(val message: String) : Remote<Nothing>
}

/** Las tareas en la nube (tabla `tasks` con RLS: solo las de la sesión). */
interface RemoteTaskStore {
    /** Sube [rows]; devuelve las que la nube aceptó, con su revisión. */
    suspend fun push(token: String, rows: List<RemoteTask>): Remote<List<RemoteTask>>

    /** Las que cambiaron después de [since], por revisión, como mucho [limit]. */
    suspend fun pull(token: String, since: Long, limit: Int): Remote<List<RemoteTask>>

    /** Las tareas [ids] tal como están en la nube. */
    suspend fun fetch(token: String, ids: List<String>): Remote<List<RemoteTask>>
}

/** Resultado de ligar el perfil del móvil a una cuenta. */
enum class LinkResult { OK, NO_PROFILE, OTHER_ACCOUNT }

/** El lado del móvil de la sincronización de tareas (Room). */
interface TaskSyncLocal {
    /** Liga el perfil a [userId] si no lo estaba; un perfil ya ligado a otra cuenta no se cambia. */
    suspend fun link(userId: String): LinkResult

    /** Tareas con cambios sin subir, borradas incluidas. */
    suspend fun pending(): List<RemoteTask>

    /** Marca subidas las [pushed] que no cambiaron desde que se leyeron, con la revisión de [accepted]. */
    suspend fun markSynced(pushed: List<RemoteTask>, accepted: List<RemoteTask>)

    /** Aplica lo que llega de la nube con `mergeRemote`, en una transacción. */
    suspend fun applyRemote(rows: List<RemoteTask>)
}

/**
 * Enlace secreto del asistente (D-045): la URL del servidor MCP con un secreto que identifica al
 * usuario. Crear uno nuevo anula el anterior; la nube guarda solo su huella.
 */
interface AssistantLinkRepository {
    /** Crea un enlace nuevo para la sesión, con la zona horaria [timeZone] del móvil. */
    suspend fun create(timeZone: String): Remote<String>

    /** Anula todos los enlaces de la sesión. */
    suspend fun revoke(): Remote<Unit>
}
