package com.isiteki.app.data.sync

import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo.State
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.TimeUnit
import org.junit.Test

// Sincronización de fondo con WorkManager (O-013): cómo se piden los trabajos.
class BackgroundSyncTest {
    @Test
    fun `el periodico es cada hora, con red y espera exponencial`() {
        val spec = BackgroundSync.periodicRequest().workSpec
        assertThat(spec.intervalDuration).isEqualTo(TimeUnit.HOURS.toMillis(1))
        assertThat(spec.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(spec.backoffPolicy).isEqualTo(BackoffPolicy.EXPONENTIAL)
        assertThat(spec.workerClassName).isEqualTo(SyncWorker::class.java.name)
    }

    @Test
    fun `la pasada en cuanto haya red pide red y espera exponencial`() {
        val spec = BackgroundSync.soonRequest().workSpec
        assertThat(spec.isPeriodic).isFalse()
        assertThat(spec.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(spec.backoffPolicy).isEqualTo(BackoffPolicy.EXPONENTIAL)
        assertThat(spec.backoffDelayDuration).isEqualTo(TimeUnit.SECONDS.toMillis(BackgroundSync.BACKOFF_SECONDS))
    }

    @Test
    fun `sin ninguna o con las anteriores terminadas se pide una nueva`() {
        assertThat(BackgroundSync.soonPolicy(emptyList())).isEqualTo(ExistingWorkPolicy.REPLACE)
        assertThat(BackgroundSync.soonPolicy(listOf(State.SUCCEEDED, State.CANCELLED))).isEqualTo(ExistingWorkPolicy.REPLACE)
    }

    @Test
    fun `con una en marcha se anade otra detras para no perder el cambio`() {
        assertThat(BackgroundSync.soonPolicy(listOf(State.RUNNING))).isEqualTo(ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    @Test
    fun `con una esperando no se acumulan duplicadas`() {
        assertThat(BackgroundSync.soonPolicy(listOf(State.ENQUEUED))).isNull()
        // La que ya espera detrás de la que corre basta.
        assertThat(BackgroundSync.soonPolicy(listOf(State.RUNNING, State.BLOCKED))).isNull()
    }
}
