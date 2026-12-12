package com.isiteki.app.feature.settings

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.repository.RoomTaskSyncLocal
import com.isiteki.app.domain.repository.AccountResult
import com.isiteki.app.domain.repository.AssistantLinkRepository
import com.isiteki.app.domain.repository.Remote
import com.isiteki.app.domain.usecase.SyncResult
import com.isiteki.app.domain.usecase.SyncTasks
import com.isiteki.app.testing.FakeAccount
import com.isiteki.app.testing.FakeCloud
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test

// CUENTA de Ajustes (D-044) y el enlace del asistente (D-045).
@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(10))
    private val account = FakeAccount(user = null)
    private val sync = SyncTasks(account, RoomTaskSyncLocal(db.profileDao, db.taskDao, db.tx, dates), FakeCloud().store, dates)
    private val links = mutableListOf<String>()
    private var revoked = 0
    private val assistant = object : AssistantLinkRepository {
        override suspend fun create(timeZone: String): Remote<String> {
            links += timeZone
            return Remote.Ok("https://p.supabase.co/functions/v1/mcp?key=isk_x")
        }

        override suspend fun revoke(): Remote<Unit> {
            revoked++
            return Remote.Ok(Unit)
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AccountViewModel(account, sync, testMode = false, zone = {
        TimeZone.of("Europe/Madrid")
    }, assistant = assistant)

    @Test
    fun `entrar pide un correo valido y despues el codigo`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.state.launchIn(backgroundScope)
        vm.open()
        vm.setEmail("jesus@ejemplo")
        vm.sendCode()
        assertThat(vm.state.value.error).isEqualTo("Revisa el correo.")
        vm.setEmail(" Jesus@Ejemplo.com ")
        vm.sendCode()
        advanceUntilIdle()
        assertThat(vm.state.value.step).isEqualTo(AccountStep.CODE)
        assertThat(vm.state.value.emailDraft).isEqualTo("jesus@ejemplo.com")
        vm.setCode("12a3")
        vm.verify()
        assertThat(vm.state.value.error).isEqualTo("El código son 6 cifras o más.")
        vm.setCode("123456")
        account.account.value = com.isiteki.app.domain.model.Account("u1", "jesus@ejemplo.com")
        vm.verify()
        advanceUntilIdle()
        assertThat(vm.state.value.step).isNull()
        // Sin perfil en este móvil, la primera sincronización lo dice.
        assertThat(vm.state.value.syncLine).isEqualTo("Termina el inicio antes de sincronizar.")
    }

    @Test
    fun `el enlace del asistente se crea con la zona del movil y anular pide confirmacion`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.state.launchIn(backgroundScope)
        vm.createAssistantLink()
        advanceUntilIdle()
        assertThat(links).containsExactly("Europe/Madrid")
        assertThat(vm.state.value.assistantUrl).endsWith("key=isk_x")
        vm.closeAssistantLink()
        vm.revokeAssistantLink()
        assertThat(revoked).isEqualTo(0)
        vm.revokeAssistantLink()
        advanceUntilIdle()
        assertThat(revoked).isEqualTo(1)
        assertThat(vm.state.value.assistantLine).isEqualTo("Enlace anulado.")
    }

    @Test
    fun `textos de cuenta y sincronizacion`() {
        assertThat(accountErrorText(AccountResult.INVALID_CODE)).isEqualTo("Código incorrecto o caducado. Pide otro.")
        assertThat(syncProblemText(SyncResult.OTHER_ACCOUNT)).isEqualTo("Este móvil ya está ligado a otra cuenta.")
        assertThat(syncProblemText(SyncResult.OK)).isNull()
        assertThat(syncedLine(0, TimeZone.UTC)).isEqualTo("Sincronizado 01/01 00:00")
    }
}
