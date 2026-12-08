package com.isiteki.app.ui

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.FakeDatabase
import com.isiteki.app.data.FakeDateProvider
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.rules.CellState
import com.isiteki.app.domain.rules.CustomHabitInput
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.dec
import com.isiteki.app.ui.screens.character.CharacterViewModel
import com.isiteki.app.ui.screens.month.MonthViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

@OptIn(ExperimentalCoroutinesApi::class)
class MonthCharacterViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun onboard(): String {
        repos.profile.completeOnboarding(
            OnboardingInput(
                "Neo",
                LocalTime(7, 30),
                CustomHabitInput("Definir 3 prioridades", Area.TIME, HabitType.NON_NEGOTIABLE),
                emptySet(),
            ),
        )
        return repos.habit.observeHabits().first().single().habit.id
    }

    @Test
    fun `mes muestra estados, porcentaje, sueno y momento del dia tocado`() = runTest(dispatcher) {
        val id = onboard()
        repos.log.setDone(id, dec(1), done = true)
        dates.set(dec(2))
        repos.review.confirm(ReviewDraft(dec(1), setOf(id), setOf(id), 7.5f, "Primer día"))
        dates.set(dec(4)) // el 2 queda cerrado y fallado; el 3 abierto

        val vm = MonthViewModel(dates, repos.habit, repos.log, repos.review)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()

        val s = vm.state.value
        assertThat(s.title).isEqualTo("Diciembre 2026")
        assertThat(s.days).hasSize(31)
        assertThat(s.canGoNext).isFalse()
        val cells = s.rows.single().cells
        assertThat(cells.take(5)).containsExactly(
            CellState.DONE,
            CellState.MISSED,
            CellState.PENDING,
            CellState.PENDING,
            CellState.FUTURE,
        ).inOrder()
        assertThat(s.rows.single().percentLabel).isEqualTo("50%")
        assertThat(s.sleep[1]).isEqualTo(7.5f) // noche del 1 al 2
        assertThat(s.selected!!.dayIndex).isEqualTo(3) // hoy por defecto

        vm.selectDay(0)
        assertThat(vm.state.value.selected!!.moment).isEqualTo("Primer día")
        assertThat(vm.state.value.selected!!.doneCount).isEqualTo(1)

        vm.previousMonth()
        assertThat(vm.state.value.title).isEqualTo("Noviembre 2026")
        assertThat(vm.state.value.rows).isEmpty()
        assertThat(vm.state.value.canGoNext).isTrue()
    }

    @Test
    fun `personaje refleja nivel global y atributos reales`() = runTest(dispatcher) {
        val id = onboard()
        val vm = CharacterViewModel(dates, repos.profile, repos.habit, repos.log, repos.review)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        repos.log.setDone(id, dec(1), done = true)
        advanceUntilIdle()

        val s = vm.state.value
        assertThat(s.name).isEqualTo("Neo")
        assertThat(s.level).isEqualTo(1)
        assertThat(s.totalXp).isEqualTo(20)
        assertThat(s.attributes.map { it.area }).containsExactlyElementsIn(Area.entries).inOrder()
        assertThat(s.attributes.first { it.area == Area.TIME }.xpIntoLevel).isEqualTo(20)
        assertThat(s.attributes.first { it.area == Area.HEALTH }.xpIntoLevel).isEqualTo(0)
    }
}
