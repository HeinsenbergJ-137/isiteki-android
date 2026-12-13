package com.isiteki.app.testing

import com.isiteki.app.domain.model.Account
import com.isiteki.app.domain.model.RemoteTask
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AccountResult
import com.isiteki.app.domain.repository.Remote
import com.isiteki.app.domain.repository.RemoteTaskStore
import com.isiteki.app.domain.repository.Session
import com.isiteki.app.domain.repository.SessionResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * La nube en memoria con las mismas reglas que `supabase/migrations/…_tasks.sql`: cada fila tiene
 * dueño (el token es el id de usuario), un borrado es definitivo, una escritura más antigua no pisa
 * la guardada y cada escritura aceptada lleva una revisión nueva.
 */
class FakeCloud {
    private data class Row(val owner: String, val task: RemoteTask)

    private val rows = mutableMapOf<String, Row>()
    private var revision = 0L
    var offline = false

    /** Cuántos lotes de [push] más falla la nube con un error de servidor (el lote entero). */
    var failNextBatches = 0

    /** Código HTTP de esos fallos: 500 por defecto; 429 si la nube pide esperar. */
    var failCode = 500

    /** Si `fetch` falla por red (la caída entre subir y bajar las rechazadas). */
    var fetchOffline = false

    /** Ids que la nube no admite nunca (como un título que no cabe en la tabla). */
    val refused = mutableSetOf<String>()

    /** La próxima subida responde 401 (token que la nube ya no admite antes de su caducidad). */
    var unauthorizedOnce = false

    /** Ids que `fetch` no devuelve aunque existan (respuesta incompleta). */
    val hiddenFromFetch = mutableSetOf<String>()

    /** Se llama antes de cada `pull`: para cambiar de cuenta o de modo a mitad de una pasada. */
    var beforePull: () -> Unit = {}

    fun all(owner: String): List<RemoteTask> = rows.values.filter { it.owner == owner }.map { it.task }

    /** Escribe como lo haría otro cliente (el otro móvil o el servidor MCP). */
    fun write(owner: String, task: RemoteTask): RemoteTask? = upsert(owner, task)

    private fun upsert(owner: String, task: RemoteTask): RemoteTask? {
        val old = rows[task.id]
        if (old != null) {
            // RLS: la fila de otro dueño no se puede actualizar.
            if (old.owner != owner) error("RLS: fila de otro usuario")
            if (old.task.isDeleted) return null
            if (task.updatedAtMillis < old.task.updatedAtMillis && !task.isDeleted) return null
        }
        val saved = task.copy(revision = ++revision)
        rows[task.id] = Row(owner, saved)
        return saved
    }

    val store = object : RemoteTaskStore {
        override suspend fun push(token: String, rows: List<RemoteTask>): Remote<List<RemoteTask>> {
            if (offline) return Remote.Offline
            if (unauthorizedOnce) {
                unauthorizedOnce = false
                return Remote.Unauthorized
            }
            if (failNextBatches > 0) {
                failNextBatches--
                return Remote.Failed("HTTP $failCode", failCode)
            }
            // Como PostgREST: una fila que no cabe tumba el lote entero.
            if (rows.any { it.id in refused }) return Remote.Failed("HTTP 400", 400)
            // RLS rechaza la fila de otro dueño con 403, como PostgREST.
            return runCatching {
                rows.mapNotNull { upsert(token, it) }
            }.fold({ Remote.Ok(it) }, { Remote.Failed(it.message.orEmpty(), 403) })
        }

        override suspend fun pull(token: String, since: Long, limit: Int): Remote<List<RemoteTask>> {
            if (offline) return Remote.Offline
            beforePull()
            return Remote.Ok(all(token).filter { (it.revision ?: 0) > since }.sortedBy { it.revision }.take(limit))
        }

        override suspend fun fetch(token: String, ids: List<String>): Remote<List<RemoteTask>> {
            if (offline || fetchOffline) return Remote.Offline
            return Remote.Ok(all(token).filter { it.id in ids && it.id !in hiddenFromFetch })
        }
    }
}

/** El proceso muere a mitad de una pasada (lo que la app no ve: ni `Stop` ni cancelación). */
class ProcessDeath : RuntimeException("Proceso terminado")

/** Cuenta en memoria: el token de acceso es el id de usuario (lo que la nube falsa usa como dueño). */
class FakeAccount(user: String? = "u1", override val isConfigured: Boolean = true) : AccountRepository {
    val account = MutableStateFlow(user?.let { Account(it, "$it@isiteki.test") })
    var cursor = 0L
    val lastSync = MutableStateFlow<Long?>(null)

    override fun observe(): Flow<Account?> = account

    override fun current(): Account? = account.value

    override suspend fun sendCode(email: String) = AccountResult.CODE_SENT

    /** Se espera antes de canjear el código (simula la red); `null` contesta en el acto. */
    var verifyGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** Se espera dentro de `signOut`, después de vaciar la sesión (la llamada a Supabase); `null`, en el acto. */
    var signOutGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** Con [verifyGate], entra como [email] igual que Supabase: publica solo si sigue queriéndose. */
    override suspend fun verify(email: String, code: String, stillWanted: () -> Boolean): AccountResult {
        val gate = verifyGate ?: return AccountResult.OK
        gate.await()
        if (!stillWanted()) return AccountResult.FAILED
        switchTo(email.substringBefore('@'))
        return AccountResult.OK
    }

    var generation = 0L
    var rejectedTokens = 0

    override suspend fun signOut() {
        generation++
        account.value = null
        cursor = 0
        signOutGate?.await()
    }

    /** Entra con otra cuenta, como `verify`: nueva generación. */
    fun switchTo(user: String) {
        generation++
        account.value = Account(user, "$user@isiteki.test")
    }

    override suspend fun accessToken(): String? = account.value?.userId

    override suspend fun session(): SessionResult {
        val user = account.value ?: return SessionResult.SignedOut
        return SessionResult.Ok(Session(user.userId, user.userId, generation))
    }

    override fun isCurrent(generation: Long): Boolean = this.generation == generation && account.value != null

    override fun tokenRejected() {
        rejectedTokens++
    }

    override suspend fun syncCursor(): Long = cursor

    /** Cuántas escrituras del cursor más mueren (el proceso cae entre la escritura en Room y la del cursor). */
    var crashCursorWrites = 0

    override suspend fun setSyncCursor(revision: Long, atMillis: Long?) {
        if (crashCursorWrites > 0) {
            crashCursorWrites--
            throw ProcessDeath()
        }
        cursor = revision
        if (atMillis != null) lastSync.value = atMillis
    }

    override fun observeLastSync(): Flow<Long?> = lastSync
}
