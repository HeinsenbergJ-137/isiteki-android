package com.isiteki.app.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.isiteki.app.IsitekiApp

/**
 * Una pasada de sincronización de fondo (D-044, O-013) con el contenedor del modo activo: en el modo
 * prueba (D-019) `SyncTasks` no hace nada. Qué se reintenta y cuándo se reprograman los avisos lo
 * decide `SyncDriver.backgroundPass`.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? IsitekiApp)?.container ?: return Result.success()
        return if (container.syncDriver.backgroundPass(runAttemptCount)) Result.retry() else Result.success()
    }
}
