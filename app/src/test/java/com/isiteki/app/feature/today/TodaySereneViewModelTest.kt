package com.isiteki.app.feature.today

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.LowMoodDismissal
import com.isiteki.app.domain.rules.nextDay
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeFocusRepository
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.FakeSoundPlayer
import com.isiteki.app.testing.FocusKit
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
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Test

// Modo sereno y ánimo bajo sostenido en Hoy (D-037). Perfil del lunes 30 de noviembre con
// «Planificar el día» (Mente, 30 min, diario) y «Respirar» (Mente, 10 min, diario).
@OptIn(ExperimentalCoroutinesApi::class)
class TodaySereneViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(NOV30)
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun seed() {
        repos.profile.completeOnboarding(onboardingInput(habit = "Planificar el día", area = Area.MIND))
        repos.habit.create(HabitDraft("Respirar", Area.MIND, HabitType.ASPIRATIONAL, 10, EVERY_DAY))
    }

    /** Confirma la revisión de cada día desde [from] con [mood] y deja hoy en el día siguiente al último. */
    private suspend fun reviews(from: LocalDate, moods: List<Int>) {
        var reviewed = from
        moods.forEach { mood ->
            dates.set(reviewed.nextDay())
            assertThat(repos.review.confirm(ReviewDraft(reviewed, emptySet(), emptySet(), null, "", mood))).isEqualTo(ReviewResult.Ok)
            reviewed = reviewed.nextDay()
        }
    }

    private fun TestScope.today(): TodayViewModel {
        val vm = FocusKit(FakeFocusRepository(), repos, dates).run {
            TodayViewModel(
                repos.journal,
                repos.log,
                repos.habit,
                repos.plan,
                settings,
                FakeSoundPlayer(),
                dates,
                focus,
                start,
                repos.monthPlan,
            )
        }
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        return vm
    }

    @Test
    fun `sin animo bajo no hay modo sereno ni empieza aqui`() = runTest(dispatcher) {
        seed()
        reviews(NOV30, listOf(1, 3))
        val vm = today()
        advanceUntilIdle()
        assertThat(vm.state.value.serene).isFalse()
        assertThat(vm.state.value.habits.map { it.title }).containsExactly("Planificar el día", "Respirar").inOrder()
        assertThat(vm.state.value.habits.none { it.startHere }).isTrue()
    }

    @Test
    fun `dos animos bajos seguidos ponen MODO SERENO y el pendiente mas corto primero`() = runTest(dispatcher) {
        seed()
        reviews(NOV30, listOf(1, 2)) // hoy, 2 de diciembre
        val vm = today()
        advanceUntilIdle()

        with(vm.state.value) {
            assertThat(serene).isTrue()
            assertThat(habits.map { it.title }).containsExactly("Respirar", "Planificar el día").inOrder()
            assertThat(habits.map { it.startHere }).containsExactly(true, false).inOrder()
        }

        // Hecho el más corto, empieza aquí pasa al siguiente pendiente. La racha no cambia por el modo.
        val breathe = repos.habit.observeHabits().first().first { it.habit.title == "Respirar" }.habit.id
        vm.toggle(breathe, dec(2), done = true)
        advanceUntilIdle()
        with(vm.state.value) {
            assertThat(habits.first().title).isEqualTo("Planificar el día")
            assertThat(habits.first().startHere).isTrue()
            assertThat(streak).isEqualTo(1)
        }
    }

    @Test
    fun `el modo sereno acaba al cuarto dia`() = runTest(dispatcher) {
        seed()
        reviews(NOV30, listOf(1, 2)) // activo del 2 al 4
        dates.set(dec(5))
        val vm = today()
        advanceUntilIdle()
        assertThat(vm.state.value.serene).isFalse()
    }

    @Test
    fun `la tarjeta de animo bajo sale una vez por semana y ENTENDIDO la quita hasta la siguiente`() = runTest(dispatcher) {
        seed()
        reviews(NOV30, List(10) { 1 }) // 10 revisiones con ánimo 1: hoy, jueves 10
        val vm = today()
        advanceUntilIdle()
        assertThat(vm.state.value.lowMoodCard).isTrue()

        vm.dismissLowMoodCard()
        advanceUntilIdle()
        assertThat(vm.state.value.lowMoodCard).isFalse()
        val profileId = db.profiles.value.keys.single()
        assertThat(settings.value.value.lowMoodDismissed).containsExactly(LowMoodDismissal(profileId, dec(7)))

        dates.set(dec(13)) // domingo: misma semana
        advanceUntilIdle()
        assertThat(vm.state.value.lowMoodCard).isFalse()
        dates.set(dec(14)) // lunes: semana nueva y siguen 10 en los últimos 14 días
        advanceUntilIdle()
        assertThat(vm.state.value.lowMoodCard).isTrue()

        // ENTENDIDO también el lunes 14 y un cambio de zona horaria vuelve al domingo 13: no reaparece.
        vm.dismissLowMoodCard()
        advanceUntilIdle()
        dates.set(dec(13))
        advanceUntilIdle()
        assertThat(vm.state.value.lowMoodCard).isFalse()
        assertThat(settings.value.value.lowMoodDismissed.map { it.weekStart }).containsExactly(dec(7), dec(14))
    }
}
