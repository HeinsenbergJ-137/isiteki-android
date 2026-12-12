package com.isiteki.app.feature.tasks

import com.google.common.truth.Truth.assertThat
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Test

// TAREAS (D-041). Hoy es el jueves 10/12/2026.
@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(10))
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()
    private val sounds = FakeSoundPlayer()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun TestScope.viewModel(): TasksViewModel {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = TasksViewModel(dates, repos.task, TaskDoneCue(settings, sounds))
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        return vm
    }

    private fun TasksViewModel.capture(text: String) {
        setDraft(text)
        add()
    }

    @Test
    fun `empieza en el inbox, vacio y sin cuenta del dia`() = runTest(dispatcher) {
        val s = viewModel().state.value
        assertThat(s.loading).isFalse()
        assertThat(s.tab).isEqualTo(TasksTab.INBOX)
        assertThat(s.inbox).isEmpty()
        assertThat(s.inboxCount).isNull()
        assertThat(s.dayCount).isNull()
    }

    @Test
    fun `capturar en INBOX deja la tarea arriba, limpia el campo y cuenta`() = runTest(dispatcher) {
        val vm = viewModel()
        dates.millis = 1_000L
        vm.capture("Llamar al banco")
        dates.millis = 2_000L
        vm.capture("Comprar pilas")
        advanceUntilIdle()
        val s = vm.state.value
        assertThat(s.draft).isEmpty()
        assertThat(s.inbox.map { it.title }).containsExactly("Comprar pilas", "Llamar al banco").inOrder()
        assertThat(s.inboxCount).isEqualTo("02")
        assertThat(s.sections).isEmpty()
    }

    @Test
    fun `un campo vacio no captura nada`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.capture("   ")
        advanceUntilIdle()
        assertThat(db.tasks.value).isEmpty()
        assertThat(vm.state.value.notice).isNull()
    }

    @Test
    fun `capturar en PROXIMO programa para hoy`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.selectTab(TasksTab.UPCOMING)
        vm.capture("Enviar factura")
        advanceUntilIdle()
        val s = vm.state.value
        assertThat(s.inbox).isEmpty()
        assertThat(s.sections.single().title).isEqualTo("// HOY · JUE 10")
        assertThat(s.dayCount).isEqualTo("HOY 0 DE 1")
    }

    @Test
    fun `la hoja programa con un atajo y hora, y la tarea sale del inbox`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.capture("Llamar al banco")
        advanceUntilIdle()
        vm.open(vm.state.value.inbox.single().id)
        advanceUntilIdle()
        val sheet = checkNotNull(vm.state.value.sheet)
        assertThat(sheet.quick.map { it.label }).containsExactly("HOY", "MAÑANA", "SÁB 12", "LUN 14").inOrder()
        assertThat(sheet.date).isNull()

        vm.pickDate(dec(11))
        vm.pickTime(LocalTime(9, 0))
        assertThat(vm.state.value.sheet?.quick?.single { it.selected }?.label).isEqualTo("MAÑANA")
        vm.save()
        advanceUntilIdle()
        val s = vm.state.value
        assertThat(s.sheet).isNull()
        assertThat(s.inbox).isEmpty()
        assertThat(s.sections.single().title).isEqualTo("// MAÑANA · VIE 11")
        assertThat(s.sections.single().rows.single().label).isEqualTo("09:00")
    }

    @Test
    fun `volver al inbox quita tambien la hora y una fecha fuera de los atajos se muestra entera`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.capture("Renovar el pasaporte")
        advanceUntilIdle()
        vm.open(vm.state.value.inbox.single().id)
        advanceUntilIdle()
        vm.pickDate(dec(22))
        vm.pickTime(LocalTime(10, 0))
        assertThat(vm.state.value.sheet?.otherDate).isEqualTo("22 dic 2026")
        vm.pickDate(null)
        assertThat(vm.state.value.sheet?.time).isNull()
    }

    @Test
    fun `un titulo vacio no se guarda y la hoja muestra el error`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.capture("Llamar")
        advanceUntilIdle()
        vm.open(vm.state.value.inbox.single().id)
        advanceUntilIdle()
        vm.setSheetTitle("  ")
        vm.save()
        advanceUntilIdle()
        assertThat(vm.state.value.sheet?.errors).containsExactly(TaskError.EMPTY_TITLE)
        assertThat(repos.task.observeTasks().first().single().title).isEqualTo("Llamar")
    }

    @Test
    fun `completar muestra la linea del dia y la tarea pasa a hechas hoy`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.selectTab(TasksTab.UPCOMING)
        vm.capture("Una")
        vm.capture("Dos")
        advanceUntilIdle()
        val id = vm.state.value.sections.single().rows.first().id
        vm.toggle(id, true)
        advanceUntilIdle()
        val s = vm.state.value
        assertThat(s.notice?.text).isEqualTo("1 de 2 hoy.")
        assertThat(s.doneTick).isEqualTo(1)
        assertThat(s.doneToday.map { it.id }).containsExactly(id)
        assertThat(s.dayCount).isEqualTo("HOY 1 DE 2")
        assertThat(s.dayProgress).isEqualTo(0.5f)

        vm.onNoticeShown(checkNotNull(s.notice).id)
        vm.toggle(id, false)
        advanceUntilIdle()
        assertThat(vm.state.value.doneToday).isEmpty()
        assertThat(vm.state.value.notice).isNull()
        // Desmarcar no vibra ni suena: solo sonó la marca de antes.
        assertThat(vm.state.value.doneTick).isEqualTo(1)
        assertThat(sounds.played).containsExactly(CelebrationSound.MARK)
    }

    @Test
    fun `al cambiar de dia lo de ayer pasa a atrasadas con su dia`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.selectTab(TasksTab.UPCOMING)
        vm.capture("Entregar")
        advanceUntilIdle()
        dates.set(dec(11))
        advanceUntilIdle()
        val section = vm.state.value.sections.single()
        assertThat(section.title).isEqualTo("// ATRASADAS")
        assertThat(section.rows.single().label).isEqualTo("JUE 10")
        assertThat(section.rows.single().overdue).isTrue()
        assertThat(vm.state.value.dayCount).isEqualTo("HOY 0 DE 1")
    }

    @Test
    fun `borrar pide dos toques y quita la tarea`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.capture("Llamar")
        advanceUntilIdle()
        vm.open(vm.state.value.inbox.single().id)
        advanceUntilIdle()
        vm.askDelete()
        assertThat(vm.state.value.sheet?.confirmDelete).isTrue()
        vm.delete()
        advanceUntilIdle()
        assertThat(vm.state.value.sheet).isNull()
        assertThat(vm.state.value.inbox).isEmpty()
        assertThat(vm.state.value.notice?.text).isEqualTo("Tarea borrada.")
    }

    @Test
    fun `un doble toque mientras se guarda escribe una sola vez y despues se puede volver a tocar`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val gated = GatedTaskRepository(repos.task)
        val vm = TasksViewModel(dates, gated, TaskDoneCue(settings, sounds))
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        repos.task.add("Llamar al banco")
        advanceUntilIdle()
        val id = repos.task.observeTasks().first().single().id
        vm.toggle(id, true)
        vm.toggle(id, true)
        assertThat(gated.setDoneCalls).isEqualTo(1)
        gated.gate.complete(Unit)
        advanceUntilIdle()
        assertThat(repos.task.observeTasks().first().single().isDone).isTrue()
        // Terminada la escritura, el siguiente toque llega al repositorio.
        vm.toggle(id, false)
        advanceUntilIdle()
        assertThat(gated.setDoneCalls).isEqualTo(2)
        assertThat(repos.task.observeTasks().first().single().isDone).isFalse()
    }
}
