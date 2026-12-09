package com.isiteki.app.feature.milestone

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.rules.CelebrationSound
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.usecase.CheckMilestones
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeDebugTools
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.FakeSoundPlayer
import com.isiteki.app.testing.NOV30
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
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Test

// Celebración grande (D-034): la cola de hitos pendientes en pantalla. Perfil del lunes 30 de noviembre
// con «Entrenar» (Cuerpo, 30 min, diario).
@OptIn(ExperimentalCoroutinesApi::class)
class MilestoneViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(NOV30)
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()
    private val sounds = FakeSoundPlayer()
    private val tools = FakeDebugTools()
    private val check = CheckMilestones(repos.journal, repos.milestone, settings)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): MilestoneViewModel {
        val vm = MilestoneViewModel(check, repos.journal, settings, sounds, tools)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        return vm
    }

    private suspend fun markDays(habitId: String, from: LocalDate, days: Int) = repeat(days) {
        val day = from.plus(it, DateTimeUnit.DAY)
        dates.set(day)
        assertThat(repos.log.setDone(habitId, day, done = true)).isEqualTo(LogResult.Ok)
    }

    /** Racha de 6 ya sembrada y el séptimo día marcado: `7 DÍAS` en la cola. */
    private suspend fun reachSevenDays(): String {
        repos.profile.completeOnboarding(onboardingInput())
        val id = repos.habit.observeHabits().first().single().habit.id
        markDays(id, NOV30, 6)
        check()
        markDays(id, dec(6), 1)
        check()
        return id
    }

    @Test
    fun `sin hitos pendientes no hay celebracion`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertThat(vm.state.value.current).isNull()
    }

    @Test
    fun `muestra el hito pendiente, suena una sola vez y al tocar no vuelve`() = runTest(dispatcher) {
        reachSevenDays()
        val vm = viewModel()
        advanceUntilIdle()

        val shown = vm.state.value.current!!
        assertThat(shown.key).isEqualTo("STREAK|7")
        assertThat(shown.title).isEqualTo("7 DÍAS")
        assertThat(shown.detail).isEqualTo("Una semana entera. Ya no es suerte.")
        assertThat(shown.announce).isTrue()

        vm.onAnnounced(shown.key)
        vm.onAnnounced(shown.key) // recomposición o rotación: no vuelve a sonar
        assertThat(sounds.played).containsExactly(CelebrationSound.MILESTONE)
        assertThat(vm.state.value.current!!.announce).isFalse()

        vm.dismiss()
        advanceUntilIdle()
        assertThat(vm.state.value.current).isNull()
        assertThat(check.observeAll().first().single().celebrated).isTrue()
    }

    @Test
    fun `sin sonidos o en silencio solo vibra`() = runTest(dispatcher) {
        reachSevenDays()
        settings.value.value = settings.value.value.copy(soundsEnabled = false)
        val vm = viewModel()
        advanceUntilIdle()
        vm.onAnnounced(vm.state.value.current!!.key)
        assertThat(sounds.played).isEmpty()
    }

    @Test
    fun `varios hitos salen uno detras de otro, del mas grande al mas pequeno`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val id = repos.habit.observeHabits().first().single().habit.id
        markDays(id, NOV30, 6)
        check()
        repos.habit.create(HabitDraft("Ruta larga", Area.BODY, HabitType.ASPIRATIONAL, 240, EVERY_DAY))
        val long = repos.habit.observeHabits().first().first { it.habit.title == "Ruta larga" }.habit.id
        dates.set(dec(6))
        repos.log.setDone(long, dec(6), done = true) // racha 7 y Cuerpo 7 h: nivel 2
        check()
        val vm = viewModel()
        advanceUntilIdle()

        assertThat(vm.state.value.current!!.title).isEqualTo("7 DÍAS")
        vm.dismiss()
        advanceUntilIdle()
        with(vm.state.value.current!!) {
            assertThat(title).isEqualTo("CUERPO · NIVEL 2")
            assertThat(detail).isEqualTo("7 h. Te faltan 8 h para el 3.")
            assertThat(announce).isTrue()
        }
    }

    @Test
    fun `simular hito pasa delante, no se guarda y desaparece al tocar`() = runTest(dispatcher) {
        reachSevenDays()
        val vm = viewModel()
        tools.simulateMilestone(MilestoneType.STREAK)
        advanceUntilIdle()
        assertThat(vm.state.value.current!!.key).isEqualTo("sim|STREAK|30")
        assertThat(vm.state.value.current!!.title).isEqualTo("30 DÍAS")

        vm.dismiss()
        advanceUntilIdle()
        assertThat(tools.simulated.value).isNull()
        // El hito real sigue esperando su turno.
        assertThat(vm.state.value.current!!.key).isEqualTo("STREAK|7")
        assertThat(check.observeAll().first().single().celebrated).isFalse()
    }

    @Test
    fun `un nivel global que desbloquea particulas las muestra`() = runTest(dispatcher) {
        reachSevenDays()
        val vm = viewModel()
        tools.simulated.value = com.isiteki.app.domain.model.Milestone(MilestoneType.GLOBAL_LEVEL, 5, null, dec(6))
        advanceUntilIdle()
        with(vm.state.value.current!!) {
            assertThat(title).isEqualTo("NIVEL 5")
            assertThat(particles).isEqualTo(6)
            assertThat(newParticles).isTrue()
        }
    }
}
