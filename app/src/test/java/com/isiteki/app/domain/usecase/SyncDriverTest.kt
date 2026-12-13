package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Account
import com.isiteki.app.domain.repository.SyncScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

// Cuándo se sincroniza (D-044, O-013): en primer plano, de fondo, qué se reintenta y qué se cancela.
class SyncDriverTest {
    private class FakeScheduler : SyncScheduler {
        val calls = mutableListOf<String>()

        override fun schedule() {
            calls += "schedule"
        }

        override suspend fun syncSoon() {
            calls += "soon"
        }

        override fun cancel() {
            calls += "cancel"
        }
    }

    private val scheduler = FakeScheduler()
    private var next: () -> SyncResult = { SyncResult.OK }
    private var passes = 0
    private var reschedules = 0
    private val driver = SyncDriver(
        sync = {
            passes++
            next()
        },
        scheduler = scheduler,
        reschedule = { reschedules++ },
    )

    private val account = Account("u1", "u1@isiteki.test")

    @Test
    fun `fuera de los datos reales se quita la sincronizacion de fondo`() = runTest {
        driver.drive(enabled = false, MutableStateFlow(account))
        assertThat(scheduler.calls).containsExactly("cancel")
        assertThat(passes).isEqualTo(0)
    }

    @Test
    fun `con sesion se programa y sincroniza y al salir se cancela`() = runTest {
        val changes = MutableStateFlow<Account?>(account)
        val job = launch { driver.drive(enabled = true, changes) }
        advanceUntilIdle()
        assertThat(scheduler.calls).containsExactly("schedule")
        assertThat(passes).isEqualTo(1)
        changes.value = null
        advanceUntilIdle()
        assertThat(scheduler.calls).containsExactly("schedule", "cancel").inOrder()
        assertThat(passes).isEqualTo(1)
        job.cancel()
    }

    @Test
    fun `sin red o con la nube fallando se pide una pasada de fondo`() = runTest {
        val retried = listOf(SyncResult.OFFLINE, SyncResult.RATE_LIMITED, SyncResult.SERVER_ERROR, SyncResult.FAILED)
        for (result in retried) {
            next = { result }
            assertThat(driver.syncNow()).isEqualTo(result)
        }
        next = { error("Respuesta ilegible") }
        assertThat(driver.syncNow()).isEqualTo(SyncResult.FAILED)
        assertThat(scheduler.calls).containsExactly("soon", "soon", "soon", "soon", "soon")
    }

    @Test
    fun `lo que reintentar no arregla no pide pasada de fondo`() = runTest {
        val final = listOf(
            SyncResult.OK,
            SyncResult.STUCK,
            SyncResult.NOT_SIGNED_IN,
            SyncResult.NO_PROFILE,
            SyncResult.OTHER_ACCOUNT,
            SyncResult.DISABLED,
        )
        for (result in final) {
            next = { result }
            driver.syncNow()
        }
        assertThat(scheduler.calls).isEmpty()
    }

    @Test
    fun `la pasada de fondo se reintenta hasta el tope sin red o con la nube fallando`() = runTest {
        val retried = listOf(SyncResult.OFFLINE, SyncResult.RATE_LIMITED, SyncResult.SERVER_ERROR, SyncResult.FAILED)
        for (result in retried) {
            next = { result }
            assertThat(driver.backgroundPass(attempt = 0)).isTrue()
            assertThat(driver.backgroundPass(attempt = SYNC_MAX_RETRIES - 1)).isTrue()
            assertThat(driver.backgroundPass(attempt = SYNC_MAX_RETRIES)).isFalse()
        }
        next = { error("Respuesta ilegible") }
        assertThat(driver.backgroundPass(attempt = 0)).isTrue()
        next = { SyncResult.STUCK }
        assertThat(driver.backgroundPass(attempt = 0)).isFalse()
        next = { SyncResult.NOT_SIGNED_IN }
        assertThat(driver.backgroundPass(attempt = 0)).isFalse()
    }

    @Test
    fun `la pasada de fondo reprograma los avisos salvo fuera de los datos reales`() = runTest {
        for (result in listOf(SyncResult.OK, SyncResult.STUCK, SyncResult.FAILED, SyncResult.OFFLINE)) {
            next = { result }
            driver.backgroundPass(attempt = 0)
        }
        assertThat(reschedules).isEqualTo(4)
        next = { SyncResult.DISABLED }
        assertThat(driver.backgroundPass(attempt = 0)).isFalse()
        assertThat(reschedules).isEqualTo(4)
    }

    @Test
    fun `un fallo al reprogramar no tumba la pasada de fondo`() = runTest {
        val failing = SyncDriver(sync = { SyncResult.OK }, scheduler = scheduler, reschedule = { error("AlarmManager") })
        assertThat(failing.backgroundPass(attempt = 0)).isFalse()
    }
}
