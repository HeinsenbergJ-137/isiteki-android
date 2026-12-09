package com.isiteki.app.feature.settings

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(8))
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel() = SettingsViewModel(repos.profile, repos.habit, settings, dates, null, repos.journal, "0.1.0")

    @Test
    fun `un usuario anterior a la Fase 4 ve sus datos y completa lo que falta`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }

        val s = vm.state.value
        assertThat(s.loaded).isTrue()
        assertThat(s.name).isEqualTo("Neo")
        assertThat(s.birthLabel).isEqualTo("—")
        assertThat(s.futureSelf.map { it.area }).containsExactly(Area.MIND, Area.BODY, Area.CAREER, Area.FAMILY).inOrder()
        assertThat(s.futureSelf.all { it.phrase.isEmpty() && it.goalHours == 500 }).isTrue()
        assertThat(s.habits.single().detail).isEqualTo("Cuerpo · 30 min · todos los días")
        assertThat(s.eveningTime).isEqualTo(LocalTime(21, 0))
        assertThat(s.version).isEqualTo("0.1.0")

        vm.setBirthDate(LocalDate(1995, 6, 15))
        vm.setFutureSelf(Area.MIND, "Leo 20 libros al año", 300)
        advanceUntilIdle()
        assertThat(vm.state.value.birthLabel).isEqualTo("15/06/1995")
        assertThat(vm.state.value.futureSelf.first().phrase).isEqualTo("Leo 20 libros al año")
    }

    @Test
    fun `Sonidos sale activado y se apaga`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()
        assertThat(vm.state.value.sounds).isTrue()

        vm.setSounds(false)
        advanceUntilIdle()
        assertThat(settings.value.value.soundsEnabled).isFalse()
        assertThat(vm.state.value.sounds).isFalse()
    }

    @Test
    fun `guardar un ajuste baja el aviso del sistema y se va al mostrarse`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }

        vm.setHardMode(false)
        advanceUntilIdle()
        val notice = vm.state.value.notice!!
        assertThat(notice.text).isEqualTo("Ajuste guardado.")
        assertThat(settings.value.value.hardMode).isFalse()

        vm.onNoticeShown(notice.id)
        assertThat(vm.state.value.notice).isNull()

        vm.setName(" ")
        advanceUntilIdle()
        assertThat(vm.state.value.notice!!.text).isEqualTo("No se pudo guardar.")
        assertThat(vm.state.value.name).isEqualTo("Neo")
    }

    @Test
    fun `archivar un habito lo pasa a la seccion Archivados`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        val id = repos.habit.observeHabits().first().single().habit.id

        vm.openHabit(id)
        advanceUntilIdle()
        assertThat(vm.state.value.editor!!.canArchive).isTrue()
        vm.askArchive()
        vm.confirmArchive()
        advanceUntilIdle()
        assertThat(vm.state.value.habits).isEmpty()
        assertThat(vm.state.value.archived.map { it.id }).containsExactly(id)
    }

    @Test
    fun `un archivo con fecha posterior a hoy aun no cuenta como archivado (Codex F4-7)`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        val id = repos.habit.observeHabits().first().single().habit.id
        vm.openHabit(id)
        advanceUntilIdle()
        vm.askArchive()
        vm.confirmArchive() // archivado el martes 8
        advanceUntilIdle()
        assertThat(vm.state.value.archived.map { it.id }).containsExactly(id)

        dates.set(dec(7)) // la fecha simulada vuelve al lunes: ese día seguía vigente
        advanceUntilIdle()
        assertThat(vm.state.value.archived).isEmpty()
        assertThat(vm.state.value.habits.single().detail).endsWith("· se archiva el 08/12")
    }

    @Test
    fun `si no se puede guardar un orden nuevo la lista vuelve al guardado (Codex F4-8)`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        backgroundScope.launch { vm.state.collect {} }
        assertThat(vm.state.value.reorderFailures).isEqualTo(0)
        vm.reorder(listOf("no-existe"))
        advanceUntilIdle()
        assertThat(vm.state.value.reorderFailures).isEqualTo(1)
        assertThat(vm.state.value.notice!!.text).isEqualTo("No se pudo guardar.")
    }
}
