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
    fun `el enlace del asistente pide confirmacion, se crea con la zona del movil y se va al copiarlo`() = runTest(dispatcher) {
        account.account.value = com.isiteki.app.domain.model.Account("u1", "jesus@ejemplo.com")
        val vm = viewModel()
        vm.state.launchIn(backgroundScope)
        vm.createAssistantLink()
        assertThat(links).isEmpty()
        assertThat(vm.state.value.assistantLine).isEqualTo("Crear uno nuevo anula el anterior.")
        vm.createAssistantLink()
        advanceUntilIdle()
        assertThat(links).containsExactly("Europe/Madrid")
        assertThat(vm.state.value.assistantUrl).endsWith("key=isk_x")
        vm.assistantLinkCopied()
        assertThat(vm.state.value.assistantUrl).isNull()
        vm.revokeAssistantLink()
        assertThat(revoked).isEqualTo(0)
        vm.revokeAssistantLink()
        advanceUntilIdle()
        assertThat(revoked).isEqualTo(1)
        assertThat(vm.state.value.assistantLine).isEqualTo("Enlace anulado.")
    }

    @Test
    fun `un enlace que llega despues de salir no se muestra`() = runTest(dispatcher) {
        account.account.value = com.isiteki.app.domain.model.Account("u1", "jesus@ejemplo.com")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = object : AssistantLinkRepository {
            override suspend fun create(timeZone: String): Remote<String> {
                gate.await()
                return Remote.Ok("https://p.supabase.co/functions/v1/mcp?key=isk_x")
            }

            override suspend fun revoke(): Remote<Unit> = Remote.Ok(Unit)
        }
        val vm = AccountViewModel(account, sync, testMode = false, zone = { TimeZone.UTC }, assistant = slow)
        vm.state.launchIn(backgroundScope)
        vm.createAssistantLink()
        vm.createAssistantLink()
        vm.signOut()
        vm.signOut()
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertThat(vm.state.value.assistantUrl).isNull()
        // Aunque otra cuenta entre después, el enlace de la anterior no aparece.
        account.account.value = com.isiteki.app.domain.model.Account("u2", "otra@ejemplo.com")
        advanceUntilIdle()
        assertThat(vm.state.value.assistantUrl).isNull()
    }

    @Test
    fun `textos de cuenta y sincronizacion`() {
        assertThat(accountErrorText(AccountResult.INVALID_CODE)).isEqualTo("Código incorrecto o caducado. Pide otro.")
        assertThat(syncProblemText(SyncResult.OTHER_ACCOUNT)).isEqualTo("Este móvil ya está ligado a otra cuenta.")
        assertThat(syncProblemText(SyncResult.OK)).isNull()
        assertThat(syncProblemText(SyncResult.RATE_LIMITED)).isEqualTo("La nube pide esperar. Se reintenta en un rato.")
        assertThat(syncProblemText(SyncResult.SERVER_ERROR)).isEqualTo("La nube no responde. Se reintenta solo.")
        assertThat(syncedLine(0, TimeZone.UTC)).isEqualTo("Sincronizado 01/01 00:00")
    }

    /** Abre el acceso y deja el código listo para `ENTRAR`. */
    private suspend fun kotlinx.coroutines.test.TestScope.readyToVerify(vm: AccountViewModel) {
        vm.open()
        vm.setEmail("jesus@ejemplo.com")
        vm.sendCode()
        advanceUntilIdle()
        vm.setCode("123456")
    }

    @Test
    fun `auditoria 19 - cancelar mientras se comprueba el codigo no deja la sesion abierta`() = runTest(dispatcher) {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        account.verifyGate = gate
        val vm = viewModel()
        vm.state.launchIn(backgroundScope)
        readyToVerify(vm)
        vm.verify()
        vm.close()
        gate.complete(Unit)
        advanceUntilIdle()
        // El repositorio no publica la sesión de un intento cancelado.
        assertThat(account.current()).isNull()
        assertThat(vm.state.value.email).isNull()
        assertThat(vm.state.value.step).isNull()
        assertThat(vm.state.value.busy).isFalse()
    }

    @Test
    fun `auditoria 19 - si la sesion ya se guardo al cancelar, se cierra`() = runTest(dispatcher) {
        // Supabase guarda la sesión y, antes de que el ViewModel lo vea, se cancela.
        val vm = AccountViewModel(
            object : com.isiteki.app.domain.repository.AccountRepository by account {
                override suspend fun verify(email: String, code: String, stillWanted: () -> Boolean): AccountResult {
                    account.switchTo("u9")
                    closeFromOutside?.invoke()
                    return AccountResult.OK
                }
            },
            sync,
            testMode = false,
            zone = { TimeZone.UTC },
        )
        closeFromOutside = { vm.close() }
        vm.state.launchIn(backgroundScope)
        readyToVerify(vm)
        vm.verify()
        advanceUntilIdle()
        assertThat(account.current()).isNull()
        assertThat(vm.state.value.step).isNull()
    }

    private var closeFromOutside: (() -> Unit)? = null

    @Test
    fun `regresion 6 - una salida lenta no borra el acceso que se abre despues`() = runTest(dispatcher) {
        account.account.value = com.isiteki.app.domain.model.Account("u1", "jesus@ejemplo.com")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        account.signOutGate = gate
        val vm = viewModel()
        vm.state.launchIn(backgroundScope)
        vm.signOut()
        vm.signOut()
        advanceUntilIdle()
        // La salida sigue esperando a Supabase; entretanto se abre un acceso nuevo.
        assertThat(account.current()).isNull()
        vm.open()
        vm.setEmail("otra@ejemplo.com")
        gate.complete(Unit)
        advanceUntilIdle()
        assertThat(vm.state.value.step).isEqualTo(AccountStep.EMAIL)
        assertThat(vm.state.value.emailDraft).isEqualTo("otra@ejemplo.com")
    }

    @Test
    fun `O-015-15 - una sincronizacion automatica cambia la linea de CUENTA`() = runTest(dispatcher) {
        // Con sesión y sin perfil: la pasada que lanza el observador (no Ajustes) acaba en NO_PROFILE.
        account.account.value = com.isiteki.app.domain.model.Account("u1", "jesus@ejemplo.com")
        val vm = viewModel()
        vm.state.launchIn(backgroundScope)
        assertThat(vm.state.value.syncLine).isNull()
        sync.run()
        advanceUntilIdle()
        assertThat(vm.state.value.syncLine).isEqualTo("Termina el inicio antes de sincronizar.")
    }
}
