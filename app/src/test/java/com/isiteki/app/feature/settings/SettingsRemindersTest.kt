package com.isiteki.app.feature.settings

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.FakeBatteryOptimization
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeDebugTools
import com.isiteki.app.testing.FakeReminderScheduler
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

// Ajustes > Avisos y DEPURACIÓN > AVISOS (D-029).
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRemindersTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()
    private val scheduler = FakeReminderScheduler(exact = false)
    private val tools = FakeDebugTools()
    private val battery = FakeBatteryOptimization(active = false)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel() = SettingsViewModel(repos.profile, settings, dates, tools, repos.journal, "0.1.0", scheduler, battery)

    @Test
    fun `el interruptor de avisos de habitos se guarda`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        assertThat(vm.state.value.habitAlarms).isTrue()

        vm.setHabitAlarms(false)
        advanceUntilIdle()
        assertThat(settings.value.value.habitAlarmsEnabled).isFalse()
        assertThat(vm.state.value.habitAlarms).isFalse()
        assertThat(vm.state.value.notice!!.text).isEqualTo("Ajuste guardado.")
    }

    @Test
    fun `avisos puntuales se vuelve a leer al volver a Ajustes`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        assertThat(vm.state.value.exactAlarms).isFalse()

        scheduler.exact = true
        vm.refreshSystemSettings()
        assertThat(vm.state.value.exactAlarms).isTrue()
    }

    @Test
    fun `con la optimizacion de bateria activa sale la linea de bateria`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        battery.active = true
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        assertThat(vm.state.value.batteryOptimized).isTrue()
    }

    @Test
    fun `sin optimizacion de bateria no sale la linea`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        assertThat(vm.state.value.batteryOptimized).isFalse()
    }

    @Test
    fun `la optimizacion de bateria se vuelve a leer al volver a Ajustes`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        battery.active = true
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        assertThat(vm.state.value.batteryOptimized).isTrue()

        // Vuelve de AJUSTAR con la app ya exenta: la línea desaparece sin reabrir Ajustes.
        battery.active = false
        vm.refreshSystemSettings()
        assertThat(vm.state.value.batteryOptimized).isFalse()

        battery.active = true
        vm.refreshSystemSettings()
        assertThat(vm.state.value.batteryOptimized).isTrue()
    }

    @Test
    fun `sin comprobacion de bateria no se muestra la linea`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = SettingsViewModel(repos.profile, settings, dates, tools, repos.journal, "0.1.0", scheduler)
        backgroundScope.launch { vm.state.collect {} }
        assertThat(vm.state.value.batteryOptimized).isFalse()
    }

    @Test
    fun `si no se abre ninguna pantalla del sistema se avisa`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }

        vm.onSystemSettingsUnavailable()
        assertThat(vm.state.value.notice!!.text).isEqualTo("No se pudieron abrir los ajustes.")
    }

    @Test
    fun `ver avisos programados despliega una linea por aviso y se pliega`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }

        vm.toggleReminders()
        advanceUntilIdle()
        assertThat(vm.state.value.debug!!.reminders).containsExactly(
            "MIÉ 09 DIC 07:00 · HÁBITO · Entrenar · 07:00",
            "MIÉ 09 DIC 21:00 · NOCHE · Hoy aún no cuenta.",
        ).inOrder()

        vm.toggleReminders()
        assertThat(vm.state.value.debug!!.reminders).isNull()

        tools.list = emptyList()
        vm.toggleReminders()
        advanceUntilIdle()
        assertThat(vm.state.value.debug!!.reminders).containsExactly("Ningún aviso en las próximas 36 h.")
    }

    @Test
    fun `disparar el siguiente aviso dice cual fue`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }

        vm.fireNextReminder()
        advanceUntilIdle()
        assertThat(tools.fired).isEqualTo(1)
        assertThat(vm.state.value.debug!!.firedReminder).isEqualTo("Disparado: MIÉ 09 DIC 07:00 · HÁBITO · Entrenar · 07:00")

        tools.list = emptyList()
        vm.fireNextReminder()
        advanceUntilIdle()
        assertThat(vm.state.value.debug!!.firedReminder).isEqualTo("Ningún aviso en las próximas 36 h.")
    }
}
