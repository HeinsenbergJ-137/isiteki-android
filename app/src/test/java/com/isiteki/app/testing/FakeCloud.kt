package com.isiteki.app.testing

import com.isiteki.app.domain.model.Account
import com.isiteki.app.domain.model.RemoteTask
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AccountResult
import com.isiteki.app.domain.repository.Remote
import com.isiteki.app.domain.repository.RemoteTaskStore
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
            return runCatching { rows.mapNotNull { upsert(token, it) } }.fold({ Remote.Ok(it) }, { Remote.Failed(it.message.orEmpty()) })
        }

        override suspend fun pull(token: String, since: Long, limit: Int): Remote<List<RemoteTask>> {
            if (offline) return Remote.Offline
            return Remote.Ok(all(token).filter { (it.revision ?: 0) > since }.sortedBy { it.revision }.take(limit))
        }

        override suspend fun fetch(token: String, ids: List<String>): Remote<List<RemoteTask>> {
            if (offline) return Remote.Offline
            return Remote.Ok(all(token).filter { it.id in ids })
        }
    }
}

/** Cuenta en memoria: el token de acceso es el id de usuario (lo que la nube falsa usa como dueño). */
class FakeAccount(user: String? = "u1", override val isConfigured: Boolean = true) : AccountRepository {
    val account = MutableStateFlow(user?.let { Account(it, "$it@isiteki.test") })
    var cursor = 0L
    val lastSync = MutableStateFlow<Long?>(null)

    override fun observe(): Flow<Account?> = account

    override fun current(): Account? = account.value

    override suspend fun sendCode(email: String) = AccountResult.CODE_SENT

    override suspend fun verify(email: String, code: String) = AccountResult.OK

    override suspend fun signOut() {
        account.value = null
        cursor = 0
    }

    override suspend fun accessToken(): String? = account.value?.userId

    override suspend fun syncCursor(): Long = cursor

    override suspend fun setSyncCursor(revision: Long, atMillis: Long) {
        cursor = revision
        lastSync.value = atMillis
    }

    override fun observeLastSync(): Flow<Long?> = lastSync
}
