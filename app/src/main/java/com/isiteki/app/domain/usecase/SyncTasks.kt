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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Cómo terminó una sincronización. [STUCK]: todo subió y bajó salvo filas que la nube no admite
 * (4xx de datos); siguen pendientes, pero no es un fallo de la pasada y no se reintenta enseguida.
 * [RATE_LIMITED]: la nube pidió esperar (429); [SERVER_ERROR]: falló la nube (5xx).
 */
enum class SyncResult { OK, STUCK, NOT_SIGNED_IN, NO_PROFILE, OTHER_ACCOUNT, OFFLINE, RATE_LIMITED, SERVER_ERROR, FAILED, DISABLED }

/** Cómo terminó la subida de una pasada. */
private enum class PushOutcome { DONE, STUCK, INCOMPLETE }

/**
 * Sincroniza las tareas con la nube (D-044): sube lo pendiente, baja lo que cambió desde el último
 * cursor y lo mezcla con `mergeRemote`. Una a la vez.
 *
 * Toda la pasada trabaja con una sola [Session] (usuario y token del mismo instante) y con la época
 * del modo activo del inicio ([activeEpoch]): si entretanto se sale, se entra con otra cuenta o se
 * cambia de modo (aunque se vuelva al mismo), no sube ni escribe nada más. Solo con los datos
 * reales: en el modo prueba (D-019) [activeEpoch] es `null`.
 */
class SyncTasks(
    private val account: AccountRepository,
    private val local: TaskSyncLocal,
    private val remote: RemoteTaskStore,
    private val dates: DateProvider,
    private val activeEpoch: () -> Long? = { 0L },
) {
    private val mutex = Mutex()

    /** Lo que corta una pasada a medias. */
    private class Stop(val result: SyncResult) : Exception()

    private val last = MutableStateFlow<SyncResult?>(null)

    /**
     * Cómo acabó la última pasada, la lance quien la lance (Ajustes, el observador, la de fondo o al
     * abrir la app): la línea de Ajustes lo muestra (O-015.15). `null` antes de la primera.
     */
    fun observeLastResult(): StateFlow<SyncResult?> = last.asStateFlow()

    suspend fun run(): SyncResult = mutex.withLock {
        val result = try {
            runLocked()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Un error inesperado sale a quien llamó (lo registra), pero la línea de Ajustes lo cuenta.
            last.value = SyncResult.FAILED
            throw e
        }
        last.value = result
        result
    }

    private suspend fun runLocked(): SyncResult {
        val epoch = activeEpoch()
        if (epoch == null || !account.isConfigured) return SyncResult.DISABLED
        // Un 401 antes de la caducidad calculada: se renueva el token una vez y se reintenta.
        repeat(2) { attempt ->
            val session = when (val s = account.session()) {
                is SessionResult.Ok -> s.session
                SessionResult.SignedOut -> return SyncResult.NOT_SIGNED_IN
                SessionResult.Offline -> return SyncResult.OFFLINE
            }
            try {
                return pass(Pass(session, epoch))
            } catch (stop: Stop) {
                if (stop.result != SyncResult.NOT_SIGNED_IN || attempt == 1 || !account.isCurrent(session.generation)) return stop.result
                account.tokenRejected()
            }
        }
        return SyncResult.NOT_SIGNED_IN
    }

    /** La sesión y la época del modo con las que empezó una pasada. */
    private class Pass(val session: Session, val epoch: Long) {
        val token get() = session.token
    }

    private suspend fun pass(p: Pass): SyncResult {
        guard(p)
        when (local.link(p.session.userId)) {
            LinkResult.NO_PROFILE -> return SyncResult.NO_PROFILE
            LinkResult.OTHER_ACCOUNT -> return SyncResult.OTHER_ACCOUNT
            LinkResult.OK -> Unit
        }
        val pushed = push(p)
        val cursor = pull(p)
        // Alguna tarea no se pudo subir (sigue pendiente): el resto sí, y se dice. La hora de
        // «Sincronizado» solo se guarda cuando todo subió y bajó. Una fila que la nube no admite
        // (STUCK) no es un fallo de la pasada: se reintenta en la siguiente, sin reintentos rápidos.
        when (pushed) {
            PushOutcome.INCOMPLETE -> return SyncResult.FAILED
            PushOutcome.STUCK -> return SyncResult.STUCK
            PushOutcome.DONE -> Unit
        }
        guard(p)
        account.setSyncCursor(cursor, dates.nowMillis())
        return SyncResult.OK
    }

    /**
     * Sube lo pendiente. [PushOutcome.STUCK] si solo quedaron filas que la nube no admite;
     * [PushOutcome.INCOMPLETE] si una rechazada no volvió al pedirla (se reintenta).
     */
    private suspend fun push(p: Pass): PushOutcome {
        guard(p)
        val pending = local.pending()
        if (pending.isEmpty()) return PushOutcome.DONE
        guard(p)
        val failed = mutableSetOf<String>()
        val accepted = when (val r = remote.push(p.token, pending)) {
            is Remote.Ok -> r.value
            // La nube no admitió el lote por una fila (4xx): se sube una a una para que esa fila no
            // frene a las demás. Se queda pendiente y se reintenta en la próxima. Un 429 o un 5xx
            // (la nube con problemas) no multiplica peticiones: se corta y se reintenta después.
            is Remote.Failed -> if (rowProblem(r)) {
                pending.flatMap { row ->
                    guard(p)
                    when (val one = remote.push(p.token, listOf(row))) {
                        is Remote.Ok -> one.value
                        is Remote.Failed -> if (rowProblem(one)) {
                            emptyList<RemoteTask>().also {
                                failed += row.id
                            }
                        } else {
                            throw Stop(failure(one))
                        }
                        else -> throw Stop(failure(one))
                    }
                }
            } else {
                throw Stop(failure(r))
            }
            else -> throw Stop(failure(r))
        }
        guard(p)
        local.markSynced(pending, accepted)
        // La nube rechazó las que tenía más nuevas (o borradas): se bajan tal como están allí y,
        // hasta entonces, siguen pendientes.
        val acceptedIds = accepted.map { it.id }.toSet()
        val rejected = pending.filter { it.id !in acceptedIds && it.id !in failed }
        if (rejected.isNotEmpty()) {
            val rows = when (val r = remote.fetch(p.token, rejected.map { it.id })) {
                is Remote.Ok -> r.value
                else -> throw Stop(failure(r))
            }
            guard(p)
            local.resolveRejected(rejected, rows)
            // Una rechazada que la nube no devolvió sigue pendiente: la pasada no se da por completa.
            if ((rejected.map { it.id } - rows.map { it.id }.toSet()).isNotEmpty()) return PushOutcome.INCOMPLETE
        }
        return if (failed.isEmpty()) PushOutcome.DONE else PushOutcome.STUCK
    }

    /**
     * Baja por páginas; cada página aplicada guarda su cursor (sin la hora de «Sincronizado»), así una
     * pasada cortada sigue desde ahí. Devuelve el cursor final.
     */
    private suspend fun pull(p: Pass): Long {
        var since = account.syncCursor()
        while (true) {
            val page = when (val r = remote.pull(p.token, since, SYNC_PAGE_SIZE)) {
                is Remote.Ok -> r.value
                else -> throw Stop(failure(r))
            }
            guard(p)
            local.applyRemote(page)
            since = nextCursor(since, page)
            guard(p)
            account.setSyncCursor(since)
            if (page.size < SYNC_PAGE_SIZE) return since
        }
    }

    /** Corta si la sesión o el modo ya no son los del inicio de la pasada. */
    private fun guard(p: Pass) {
        if (activeEpoch() != p.epoch) throw Stop(SyncResult.DISABLED)
        if (!account.isCurrent(p.session.generation)) throw Stop(SyncResult.NOT_SIGNED_IN)
    }

    /** Un rechazo por la fila (4xx de datos), no por la sesión ni por la nube saturada o caída. */
    private fun rowProblem(r: Remote.Failed): Boolean = r.code in 400..499 && r.code != 401 && r.code != 408 && r.code != 429

    private fun failure(r: Remote<*>): SyncResult = when (r) {
        Remote.Offline -> SyncResult.OFFLINE
        Remote.Unauthorized -> SyncResult.NOT_SIGNED_IN
        is Remote.Failed -> syncFailureOf(r.code)
        is Remote.Ok -> SyncResult.FAILED
    }
}

/** Resultado de una respuesta fallida de la nube por su código HTTP (O-015.15). */
fun syncFailureOf(httpCode: Int): SyncResult = when (httpCode) {
    429 -> SyncResult.RATE_LIMITED
    in 500..599 -> SyncResult.SERVER_ERROR
    else -> SyncResult.FAILED
}
