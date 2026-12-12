package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.LinkResult
import com.isiteki.app.domain.repository.Remote
import com.isiteki.app.domain.repository.RemoteTaskStore
import com.isiteki.app.domain.repository.TaskSyncLocal
import com.isiteki.app.domain.rules.SYNC_PAGE_SIZE
import com.isiteki.app.domain.rules.nextCursor
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Cómo terminó una sincronización. */
enum class SyncResult { OK, NOT_SIGNED_IN, NO_PROFILE, OTHER_ACCOUNT, OFFLINE, FAILED, DISABLED }

/**
 * Sincroniza las tareas con la nube (D-044): sube lo pendiente, baja lo que cambió desde el último
 * cursor y lo mezcla con `mergeRemote`. Una a la vez. Solo con los datos reales: en el modo prueba
 * (D-019) se construye con [enabled] `false` y no hace nada.
 */
class SyncTasks(
    private val account: AccountRepository,
    private val local: TaskSyncLocal,
    private val remote: RemoteTaskStore,
    private val dates: DateProvider,
    private val enabled: Boolean = true,
) {
    private val mutex = Mutex()

    suspend fun run(): SyncResult = mutex.withLock {
        if (!enabled || !account.isConfigured) return SyncResult.DISABLED
        val user = account.current() ?: return SyncResult.NOT_SIGNED_IN
        when (local.link(user.userId)) {
            LinkResult.NO_PROFILE -> return SyncResult.NO_PROFILE
            LinkResult.OTHER_ACCOUNT -> return SyncResult.OTHER_ACCOUNT
            LinkResult.OK -> Unit
        }
        val token = account.accessToken() ?: return SyncResult.OFFLINE
        push(token)?.let { return it }
        pull(token)
    }

    /** Sube lo pendiente. `null` si fue bien; si no, el motivo. */
    private suspend fun push(token: String): SyncResult? {
        val pending = local.pending()
        if (pending.isEmpty()) return null
        val accepted = when (val r = remote.push(token, pending)) {
            is Remote.Ok -> r.value
            else -> return failure(r)
        }
        local.markSynced(pending, accepted)
        // La nube rechazó las que tenía más nuevas (o borradas): se bajan tal como están allí.
        val rejected = pending.map { it.id } - accepted.map { it.id }.toSet()
        if (rejected.isNotEmpty()) {
            when (val r = remote.fetch(token, rejected)) {
                is Remote.Ok -> local.applyRemote(r.value)
                else -> return failure(r)
            }
        }
        return null
    }

    private suspend fun pull(token: String): SyncResult {
        var since = account.syncCursor()
        while (true) {
            val page = when (val r = remote.pull(token, since, SYNC_PAGE_SIZE)) {
                is Remote.Ok -> r.value
                else -> return failure(r)
            }
            local.applyRemote(page)
            since = nextCursor(since, page)
            if (page.size < SYNC_PAGE_SIZE) break
        }
        account.setSyncCursor(since, dates.nowMillis())
        return SyncResult.OK
    }

    private fun failure(r: Remote<*>): SyncResult = when (r) {
        Remote.Offline -> SyncResult.OFFLINE
        Remote.Unauthorized -> SyncResult.NOT_SIGNED_IN
        else -> SyncResult.FAILED
    }
}
