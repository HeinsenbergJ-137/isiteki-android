package com.isiteki.app.feature.settings

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.ReminderKind
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeReminderScheduler
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalTime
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

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel() = SettingsViewModel(repos.profile, settings, dates, tools, repos.journal, "0.1.0", scheduler)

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
        vm.refreshExactAlarms()
        assertThat(vm.state.value.exactAlarms).isTrue()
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

private class FakeDebugTools : DebugTools {
    var list = listOf(
        Reminder("habit|h|2026-12-09", Instant.fromEpochSeconds(1), ReminderKind.HABIT, dec(9), LocalTime(7, 0), "Entrenar · 07:00"),
        Reminder("evening|2026-12-09", Instant.fromEpochSeconds(2), ReminderKind.EVENING, dec(9), LocalTime(21, 0), "Hoy aún no cuenta."),
    )
    var fired = 0

    override val isTestMode = true
    override val scenarios = emptyList<ScenarioInfo>()

    override fun observeOffsetDays(): Flow<Int> = flowOf(0)

    override suspend fun shiftDays(delta: Int) = Unit

    override suspend fun resetSimulatedDate() = Unit

    override suspend fun loadScenario(id: String) = Unit

    override suspend fun resetRealData() = Unit

    override suspend fun upcomingReminders(): List<Reminder> = list

    override suspend fun fireNextReminder(): Reminder? = list.firstOrNull()?.also { fired++ }

    val oneMinute = MutableStateFlow(false)

    override fun observeOneMinuteFocus(): Flow<Boolean> = oneMinute

    override suspend fun setOneMinuteFocus(enabled: Boolean) {
        oneMinute.value = enabled
    }
}
