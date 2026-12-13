package com.isiteki.app.data.sync

import androidx.work.BackoffPolicy
import androidx.work.NetworkType
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.usecase.SyncResult
import java.util.concurrent.TimeUnit
import org.junit.Test

// Sincronización de fondo con WorkManager (O-013): qué se reintenta y cómo se piden los trabajos.
class BackgroundSyncTest {
    @Test
    fun `sin red o con la nube fallando se reintenta hasta el tope`() {
        for (result in listOf(SyncResult.OFFLINE, SyncResult.FAILED)) {
            assertThat(shouldRetrySync(result, 0)).isTrue()
            assertThat(shouldRetrySync(result, SYNC_MAX_RETRIES - 1)).isTrue()
            assertThat(shouldRetrySync(result, SYNC_MAX_RETRIES)).isFalse()
        }
    }

    @Test
    fun `lo que reintentar no arregla no se reintenta`() {
        val final = listOf(SyncResult.OK, SyncResult.NOT_SIGNED_IN, SyncResult.NO_PROFILE, SyncResult.OTHER_ACCOUNT, SyncResult.DISABLED)
        for (result in final) assertThat(shouldRetrySync(result, 0)).isFalse()
    }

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
}
