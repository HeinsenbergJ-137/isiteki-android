package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Account
import com.isiteki.app.domain.model.RemoteTask
import kotlinx.coroutines.flow.Flow

// Contratos de la cuenta y la sincronización (D-044, Fase 11). La implementación con Supabase vive en
// `data/remote`; qué gana en un conflicto lo decide `SyncRules`, y quién sincroniza, `SyncTasks`.

/**
 * La sesión para una operación con la nube: usuario y token leídos juntos, y la [generation] de la
 * sesión en ese momento. Salir, entrar con otra cuenta o perder la sesión cambia la generación: lo
 * que empezó antes ya no escribe nada (`isCurrent`).
 */
data class Session(val userId: String, val token: String, val generation: Long)

/** Si hay sesión para trabajar con la nube, o por qué no. */
sealed interface SessionResult {
    data class Ok(val session: Session) : SessionResult

    data object SignedOut : SessionResult

    data object Offline : SessionResult
}

/** Resultado de entrar con el código del correo. */
enum class AccountResult { OK, CODE_SENT, INVALID_EMAIL, INVALID_CODE, OFFLINE, NOT_CONFIGURED, FAILED }

interface AccountRepository {
    /** Si esta compilación sabe a qué proyecto de Supabase hablar. Sin él, no hay cuentas. */
    val isConfigured: Boolean

    fun observe(): Flow<Account?>

    fun current(): Account?

    /** Pide a Supabase que mande el código de acceso a [email] (crea la cuenta si no existe). */
    suspend fun sendCode(email: String): AccountResult

    /**
     * Entra con el [code] que llegó a [email]. [stillWanted] se comprueba justo antes de publicar la
     * sesión: si el acceso se canceló entretanto, no se guarda nada y la respuesta es `FAILED`.
     */
    suspend fun verify(email: String, code: String, stillWanted: () -> Boolean = { true }): AccountResult

    /** Sale: borra la sesión del móvil y el cursor de sincronización. Los datos locales se quedan. */
    suspend fun signOut()

    /** Token de acceso vigente (lo renueva si caducó); `null` sin sesión o sin conexión. */
    suspend fun accessToken(): String?

    /** Usuario, token y generación del mismo instante (renueva el token si caducó). */
    suspend fun session(): SessionResult

    /** Si [generation] sigue siendo la sesión actual: nadie salió ni entró con otra cuenta desde entonces. */
    fun isCurrent(generation: Long): Boolean

    /** La nube rechazó el token (401) antes de su caducidad: la próxima vez se renueva. */
    fun tokenRejected()

    /** Revisión de la nube hasta la que ya se bajó todo. */
    suspend fun syncCursor(): Long

    /** Guarda el cursor; con [atMillis], también la hora de la última sincronización completa. */
    suspend fun setSyncCursor(revision: Long, atMillis: Long? = null)

    /** Instante de la última sincronización completa, o `null`. */
    fun observeLastSync(): Flow<Long?>
}

/** Respuesta de la nube: el valor, o por qué no llegó. */
sealed interface Remote<out T> {
    data class Ok<T>(val value: T) : Remote<T>

    data object Offline : Remote<Nothing>

    data object Unauthorized : Remote<Nothing>

    /** [code]: el HTTP de la respuesta, o 0 si no lo hubo (respuesta ilegible). */
    data class Failed(val message: String, val code: Int = 0) : Remote<Nothing>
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

    /**
     * Marca subidas las [accepted] que no cambiaron desde que se leyeron en [pushed], con su revisión.
     * Las rechazadas siguen pendientes hasta `resolveRejected`: si no, se perderían con una caída de red.
     */
    suspend fun markSynced(pushed: List<RemoteTask>, accepted: List<RemoteTask>)

    /**
     * Las [sent] que la nube rechazó, con su versión de allí ([remote]): cada una que no cambió desde
     * que se envió pasa a ser la de la nube, ya subida. Las que no vinieron siguen pendientes.
     */
    suspend fun resolveRejected(sent: List<RemoteTask>, remote: List<RemoteTask>)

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
