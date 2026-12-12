package com.isiteki.app.testing

import com.isiteki.app.domain.repository.TaskRepository
import com.isiteki.app.domain.repository.TaskResult
import kotlinx.coroutines.CompletableDeferred

/**
 * [TaskRepository] cuyo `setDone` se queda suspendido hasta abrir la [gate]: simula una escritura
 * lenta para probar el doble toque (O-007). Cuenta las llamadas que llegan al repositorio.
 */
class GatedTaskRepository(private val inner: TaskRepository) : TaskRepository by inner {
    var gate = CompletableDeferred<Unit>()
    var setDoneCalls = 0
        private set

    override suspend fun setDone(id: String, done: Boolean): TaskResult {
        setDoneCalls++
        gate.await()
        return inner.setDone(id, done)
    }
}
