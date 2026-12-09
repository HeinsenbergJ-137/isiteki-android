package com.isiteki.app.feature.month

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.rules.CellState
import com.isiteki.app.domain.rules.CustomHabitInput
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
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
class MonthViewModelTest {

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

        val vm = MonthViewModel(dates, repos.journal)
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
    fun `sin perfil ni habitos el mes sale vacio`() = runTest(dispatcher) {
        val vm = MonthViewModel(dates, repos.journal)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        with(vm.state.value) {
            assertThat(loading).isFalse()
            assertThat(title).isEqualTo("Diciembre 2026")
            assertThat(rows).isEmpty()
            assertThat(sleep.all { it == null }).isTrue()
            assertThat(selected!!.scheduledCount).isEqualTo(0)
            assertThat(selected!!.moment).isNull()
        }
    }

    @Test
    fun `en enero se vuelve a diciembre del año anterior y no se pasa del mes actual`() = runTest(dispatcher) {
        val id = onboard() // alta el 1/12/2026
        dates.set(LocalDate(2026, 12, 31))
        repos.log.setDone(id, LocalDate(2026, 12, 31), done = true)
        dates.set(LocalDate(2027, 1, 1))

        val vm = MonthViewModel(dates, repos.journal)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        assertThat(vm.state.value.title).isEqualTo("Enero 2027")
        assertThat(vm.state.value.canGoNext).isFalse()

        vm.previousMonth()
        with(vm.state.value) {
            assertThat(title).isEqualTo("Diciembre 2026")
            assertThat(canGoNext).isTrue()
            assertThat(rows.single().cells[30]).isEqualTo(CellState.DONE)
        }
        vm.nextMonth()
        assertThat(vm.state.value.title).isEqualTo("Enero 2027")
    }
}
