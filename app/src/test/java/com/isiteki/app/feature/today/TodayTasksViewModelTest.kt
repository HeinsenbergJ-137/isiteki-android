package com.isiteki.app.feature.today

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.rules.CelebrationSound
import com.isiteki.app.domain.rules.TaskError
import com.isiteki.app.domain.usecase.TaskDoneCue
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.FakeSoundPlayer
import com.isiteki.app.testing.GatedTaskRepository
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Test

// Bloque de tareas de Hoy (D-041). Hoy es el jueves 10/12/2026.
@OptIn(ExperimentalCoroutinesApi::class)
class TodayTasksViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()
    private val sounds = FakeSoundPlayer()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun TestScope.viewModel(): TodayTasksViewModel {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = TodayTasksViewModel(dates, repos.task, TaskDoneCue(settings, sounds))
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        return vm
    }

    private suspend fun add(title: String, date: LocalDate? = null, time: LocalTime? = null) =
        (repos.task.add(title, date, time) as TaskResult.Ok).task

    @Test
    fun `sin tareas de hoy ni inbox el bloque no existe`() = runTest(dispatcher) {
        val vm = viewModel()
        add("Mañana", dec(10))
        advanceUntilIdle()
        assertThat(vm.state.value.isEmpty).isTrue()
    }

    @Test
    fun `solo con inbox sale el enlace, sin filas ni cuenta`() = runTest(dispatcher) {
        val vm = viewModel()
        add("Capturada")
        advanceUntilIdle()
        val s = vm.state.value
        assertThat(s.rows).isEmpty()
        assertThat(s.count).isNull()
        assertThat(s.inbox).isEqualTo("INBOX 01 ›")
    }

    @Test
    fun `atrasadas primero, despues hoy por hora y al final las hechas`() = runTest(dispatcher) {
        val vm = viewModel()
        add("Ayer", dec(9))
        dates.set(dec(10))
        add("Sin hora", dec(10))
        add("Temprano", dec(10), LocalTime(8, 0))
        val done = add("Hecha", dec(10))
        repos.task.setDone(done.id, true)
        advanceUntilIdle()
        val s = vm.state.value
        assertThat(s.rows.map { it.title }).containsExactly("Ayer", "Temprano", "Sin hora", "Hecha").inOrder()
        assertThat(s.rows.map { it.label }).containsExactly("MIÉ 9", "08:00", null, null).inOrder()
        assertThat(s.rows.first().overdue).isTrue()
        assertThat(s.count).isEqualTo("1 DE 4")
    }

    @Test
    fun `marcar y desmarcar desde Hoy escribe por el repositorio`() = runTest(dispatcher) {
        val vm = viewModel()
        val task = add("Llamar", dec(9))
        advanceUntilIdle()
        vm.toggle(task.id, true)
        advanceUntilIdle()
        assertThat(vm.state.value.rows.single().done).isTrue()
        assertThat(vm.state.value.count).isEqualTo("1 DE 1")
        assertThat(vm.state.value.doneTick).isEqualTo(1)
        vm.toggle(task.id, false)
        advanceUntilIdle()
        assertThat(vm.state.value.rows.single().done).isFalse()
        assertThat(vm.state.value.doneTick).isEqualTo(1)
    }

    @Test
    fun `un toque que no se puede aplicar lo dice y no vibra`() = runTest(dispatcher) {
        val vm = viewModel()
        val task = add("Llamar", dec(9))
        repos.task.setDone(task.id, true)
        dates.set(dec(10))
        advanceUntilIdle()
        // Hecha ayer: ya no está en Hoy, pero un toque tardío no la reabre.
        vm.toggle(task.id, false)
        advanceUntilIdle()
        assertThat(vm.state.value.notice).isEqualTo("Se completó otro día: ya no se desmarca.")
        assertThat(vm.state.value.doneTick).isEqualTo(0)
        assertThat(
            todayTaskNotice(TaskResult.Invalid(setOf(TaskError.TOO_MANY))),
        ).isEqualTo("Demasiadas tareas abiertas. Cierra otra antes.")
    }

    @Test
    fun `completar suena marca salvo con Sonidos apagado o el movil en silencio`() = runTest(dispatcher) {
        val vm = viewModel()
        val a = add("A", dec(9))
        val b = add("B", dec(9))
        val c = add("C", dec(9))
        vm.toggle(a.id, true)
        advanceUntilIdle()
        assertThat(sounds.played).containsExactly(CelebrationSound.MARK)
        // Desmarcar no suena.
        vm.toggle(a.id, false)
        advanceUntilIdle()
        settings.setSoundsEnabled(false)
        vm.toggle(b.id, true)
        advanceUntilIdle()
        settings.setSoundsEnabled(true)
        sounds.ringerAudible = false
        vm.toggle(c.id, true)
        advanceUntilIdle()
        assertThat(sounds.played).containsExactly(CelebrationSound.MARK)
        assertThat(vm.state.value.doneTick).isEqualTo(3)
    }

    @Test
    fun `un doble toque mientras se guarda escribe una sola vez y suena una vez`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val gated = GatedTaskRepository(repos.task)
        val vm = TodayTasksViewModel(dates, gated, TaskDoneCue(settings, sounds))
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        val task = add("Hoy", dec(9))
        advanceUntilIdle()
        vm.toggle(task.id, true)
        vm.toggle(task.id, true)
        assertThat(gated.setDoneCalls).isEqualTo(1)
        gated.gate.complete(Unit)
        advanceUntilIdle()
        assertThat(vm.state.value.doneTick).isEqualTo(1)
        vm.toggle(task.id, false)
        advanceUntilIdle()
        assertThat(gated.setDoneCalls).isEqualTo(2)
    }
}
