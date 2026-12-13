package com.isiteki.app.data.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.isiteki.app.domain.repository.SyncScheduler
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sincronización de fondo con WorkManager (D-044, O-013): un trabajo periódico cada hora mientras hay
 * sesión y un trabajo único «en cuanto haya red» cuando una sincronización en primer plano no pudo
 * terminar. Los dos piden red y reintentan con espera exponencial.
 *
 * Android decide cuándo corre (Doze, ahorro de batería): con la app cerrada, una tarea con hora que
 * crea el asistente llega en la siguiente ventana de mantenimiento, no al instante (sin push).
 */
class BackgroundSync(context: Context) : SyncScheduler {
    private val appContext = context.applicationContext
    private val work get() = WorkManager.getInstance(appContext)

    /**
     * Programa el periódico. `UPDATE` y no `KEEP`: si una versión nueva de la app cambia la petición
     * (restricciones, intervalo), se aplica sin cancelar; y a diferencia de `CANCEL_AND_REENQUEUE`,
     * llamarlo a cada arranque no reinicia el periodo ni corta una pasada en marcha.
     */
    override fun schedule() {
        work.enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, periodicRequest())
    }

    /** Una pasada en cuanto haya red, con la política de [soonPolicy] según la que ya haya. */
    override suspend fun syncSoon() {
        val states = withContext(Dispatchers.IO) {
            runCatching { work.getWorkInfosForUniqueWork(SOON_NAME).get().map { it.state } }.getOrDefault(emptyList())
        }
        val policy = soonPolicy(states) ?: return
        work.enqueueUniqueWork(SOON_NAME, policy, soonRequest())
    }

    /** Sin sesión o fuera de los datos reales, no hay nada que sincronizar. */
    override fun cancel() {
        work.cancelUniqueWork(PERIODIC_NAME)
        work.cancelUniqueWork(SOON_NAME)
    }

    companion object {
        const val PERIODIC_NAME = "isiteki-sync"
        const val SOON_NAME = "isiteki-sync-soon"
        const val PERIOD_HOURS = 1L
        const val BACKOFF_SECONDS = 30L

        private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun periodicRequest(): PeriodicWorkRequest = PeriodicWorkRequestBuilder<SyncWorker>(PERIOD_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()

        fun soonRequest(): OneTimeWorkRequest = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()

        /**
         * Hasta la Fase 11 la sincronización de fondo era una alarma inexacta repetida (`SyncAlarm`), que
         * AlarmManager conserva al actualizar la app. Se cancela al arrancar, con el mismo `PendingIntent`
         * que la creó; si ya no existe, no hace nada.
         */
        fun cancelLegacyAlarm(context: Context, receiver: Class<*>) {
            val intent = Intent(context, receiver).setAction(LEGACY_ACTION).setData("isiteki://sync".toUri())
            val pending = PendingIntent.getBroadcast(
                context,
                LEGACY_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return
            context.getSystemService(AlarmManager::class.java)?.cancel(pending)
            pending.cancel()
        }

        /**
         * Cómo pedir una pasada «en cuanto haya red» según los estados de la cadena que ya hay:
         * - una esperando sin empezar (`ENQUEUED` o `BLOCKED` tras otra): ya bajará lo nuevo, nada (`null`);
         * - una en marcha (`RUNNING`): puede haber leído antes del cambio, así que se añade otra detrás
         *   (`APPEND_OR_REPLACE`); como esa queda `BLOCKED`, nunca hay más de una esperando;
         * - ninguna, o terminadas: una nueva (`REPLACE`).
         */
        fun soonPolicy(states: List<WorkInfo.State>): ExistingWorkPolicy? = when {
            states.any { it == WorkInfo.State.ENQUEUED || it == WorkInfo.State.BLOCKED } -> null
            states.any { it == WorkInfo.State.RUNNING } -> ExistingWorkPolicy.APPEND_OR_REPLACE
            else -> ExistingWorkPolicy.REPLACE
        }

        private const val LEGACY_ACTION = "com.isiteki.app.SYNC"
        private const val LEGACY_REQUEST_CODE = 0x5e11
    }
}
