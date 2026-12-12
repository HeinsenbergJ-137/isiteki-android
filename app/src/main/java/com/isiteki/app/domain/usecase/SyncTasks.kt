package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.model.RemoteTask
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.LinkResult
import com.isiteki.app.domain.repository.Remote
import com.isiteki.app.domain.repository.RemoteTaskStore
import com.isiteki.app.domain.repository.Session
import com.isiteki.app.domain.repository.SessionResult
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
 * cursor y lo mezcla con `mergeRemote`. Una a la vez.
 *
 * Toda la pasada trabaja con una sola [Session] (usuario y token del mismo instante): si entretanto
 * se sale, se entra con otra cuenta o se cambia de modo ([active] pasa a `false`), no escribe nada
 * más en el móvil. Solo con los datos reales: en el modo prueba (D-019) [active] es `false`.
 */
class SyncTasks(
    private val account: AccountRepository,
    private val local: TaskSyncLocal,
    private val remote: RemoteTaskStore,
    private val dates: DateProvider,
    private val active: () -> Boolean = { true },
) {
    private val mutex = Mutex()

    /** Lo que corta una pasada a medias. */
    private class Stop(val result: SyncResult) : Exception()

    suspend fun run(): SyncResult = mutex.withLock {
        if (!active() || !account.isConfigured) return SyncResult.DISABLED
        // Un 401 antes de la caducidad calculada: se renueva el token una vez y se reintenta.
        repeat(2) { attempt ->
            val session = when (val s = account.session()) {
                is SessionResult.Ok -> s.session
                SessionResult.SignedOut -> return SyncResult.NOT_SIGNED_IN
                SessionResult.Offline -> return SyncResult.OFFLINE
            }
            try {
                return pass(session)
            } catch (stop: Stop) {
                if (stop.result != SyncResult.NOT_SIGNED_IN || attempt == 1 || !account.isCurrent(session.generation)) return stop.result
                account.tokenRejected()
            }
        }
        SyncResult.NOT_SIGNED_IN
    }

    private suspend fun pass(session: Session): SyncResult {
        guard(session)
        when (local.link(session.userId)) {
            LinkResult.NO_PROFILE -> return SyncResult.NO_PROFILE
            LinkResult.OTHER_ACCOUNT -> return SyncResult.OTHER_ACCOUNT
            LinkResult.OK -> Unit
        }
        val pushed = push(session)
        pull(session)
        // Alguna tarea no se pudo subir (sigue pendiente): el resto sí, y se dice.
        return if (pushed) SyncResult.OK else SyncResult.FAILED
    }

    /** Sube lo pendiente. `false` si alguna fila se quedó sin subir. */
    private suspend fun push(session: Session): Boolean {
        val pending = local.pending()
        if (pending.isEmpty()) return true
        val failed = mutableSetOf<String>()
        val accepted = when (val r = remote.push(session.token, pending)) {
            is Remote.Ok -> r.value
            // La nube rechazó el lote entero (una fila que no admite): se sube una a una para que
            // esa fila no frene a las demás. Se queda pendiente y se reintenta en la próxima.
            is Remote.Failed -> pending.flatMap { row ->
                when (val one = remote.push(session.token, listOf(row))) {
                    is Remote.Ok -> one.value
                    is Remote.Failed -> emptyList<RemoteTask>().also { failed += row.id }
                    else -> throw Stop(failure(one))
                }
            }
            else -> throw Stop(failure(r))
        }
        guard(session)
        local.markSynced(pending, accepted)
        // La nube rechazó las que tenía más nuevas (o borradas): se bajan tal como están allí y,
        // hasta entonces, siguen pendientes.
        val acceptedIds = accepted.map { it.id }.toSet()
        val rejected = pending.filter { it.id !in acceptedIds && it.id !in failed }
        if (rejected.isNotEmpty()) {
            val rows = when (val r = remote.fetch(session.token, rejected.map { it.id })) {
                is Remote.Ok -> r.value
                else -> throw Stop(failure(r))
            }
            guard(session)
            local.resolveRejected(rejected, rows)
        }
        return failed.isEmpty()
    }

    /** Baja por páginas; cada página aplicada guarda su cursor, así una pasada cortada sigue desde ahí. */
    private suspend fun pull(session: Session) {
        var since = account.syncCursor()
        while (true) {
            val page = when (val r = remote.pull(session.token, since, SYNC_PAGE_SIZE)) {
                is Remote.Ok -> r.value
                else -> throw Stop(failure(r))
            }
            guard(session)
            local.applyRemote(page)
            since = nextCursor(since, page)
            guard(session)
            account.setSyncCursor(since, dates.nowMillis())
            if (page.size < SYNC_PAGE_SIZE) break
        }
    }

    /** Corta si la sesión o el modo ya no son los del inicio de la pasada. */
    private fun guard(session: Session) {
        if (!active()) throw Stop(SyncResult.DISABLED)
        if (!account.isCurrent(session.generation)) throw Stop(SyncResult.NOT_SIGNED_IN)
    }

    private fun failure(r: Remote<*>): SyncResult = when (r) {
        Remote.Offline -> SyncResult.OFFLINE
        Remote.Unauthorized -> SyncResult.NOT_SIGNED_IN
        else -> SyncResult.FAILED
    }
}
