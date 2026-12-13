package com.isiteki.app.data.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.isiteki.app.IsitekiApp
import com.isiteki.app.domain.usecase.SyncResult
import kotlinx.coroutines.CancellationException

/**
 * Una pasada de sincronización de fondo (D-044, O-013) con el contenedor del modo activo: en el modo
 * prueba (D-019) `SyncTasks` no hace nada. Si bajó algo, se reprograman los avisos (una tarea con
 * hora creada por el asistente).
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? IsitekiApp)?.container ?: return Result.success()
        val result = try {
            container.syncTasks.run().also { if (it == SyncResult.OK) container.rescheduleReminders() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("IsitekiSync", "Sincronización de fondo fallida", e)
            SyncResult.FAILED
        }
        return if (shouldRetrySync(result, runAttemptCount)) Result.retry() else Result.success()
    }
}

/** Reintentos de una pasada de fondo antes de esperar a la siguiente (el periódico sigue). */
const val SYNC_MAX_RETRIES = 5

/**
 * Si una pasada de fondo que terminó en [result] se reintenta (con espera exponencial) en su intento
 * [attempt] (0 el primero). Sin red o con la nube fallando, sí, hasta [SYNC_MAX_RETRIES]; sin sesión,
 * sin perfil, con otra cuenta o en el modo prueba, reintentar no cambia nada.
 */
fun shouldRetrySync(result: SyncResult, attempt: Int): Boolean =
    (result == SyncResult.OFFLINE || result == SyncResult.FAILED) && attempt < SYNC_MAX_RETRIES
