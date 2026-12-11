package com.isiteki.app.feature.today

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.testing.EVERY_DAY
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeFocusRepository
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.FakeSoundPlayer
import com.isiteki.app.testing.FocusKit
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth
import org.junit.After
import org.junit.Before
import org.junit.Test

// Hoy con el plan del día (D-028): orden de agenda, «Solo hoy», quitados y entradas al plan.
@OptIn(ExperimentalCoroutinesApi::class)
class TodayPlanViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9)) // miércoles
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()
    private val sounds = FakeSoundPlayer()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** «Entrenar» (30 min, sin hora) y «Leer» (20 min, 07:00), los dos diarios. Devuelve sus ids. */
    private suspend fun seed(): Pair<String, String> {
        repos.profile.completeOnboarding(onboardingInput())
        repos.habit.create(HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(EVERY_DAY), LocalTime(7, 0)))
        val all = repos.habit.observeHabits().first().map { it.habit }
        return all.first { it.title == "Entrenar" }.id to all.first { it.title == "Leer" }.id
    }

    private fun today() = FocusKit(FakeFocusRepository(), repos, dates).run {
        TodayViewModel(repos.journal, repos.log, repos.habit, repos.plan, settings, sounds, dates, focus, start, repos.monthPlan)
    }

    private fun TestScope.collect(flow: Flow<*>) {
        backgroundScope.launch(dispatcher) { flow.collect {} }
    }

    @Test
    fun `los habitos con hora van primero, por hora, con la hora a la izquierda`() = runTest(dispatcher) {
        val (train, read) = seed()
        val vm = today()
        collect(vm.state)
        with(vm.state.value) {
            assertThat(habits.map { it.id }).containsExactly(read, train).inOrder()
            assertThat(timeColumn).isTrue()
            assertThat(habits[0].time).isEqualTo("07:00")
            assertThat(habits[0].timeChanged).isFalse()
            assertThat(habits[1].time).isNull()
        }
        // Entrenar a las 06:30 solo hoy: pasa delante, con la hora en blanco.
        repos.plan.save(DayPlan(train, dec(9), startTime = LocalTime(6, 30)))
        with(vm.state.value) {
            assertThat(habits.map { it.id }).containsExactly(train, read).inOrder()
            assertThat(habits[0].time).isEqualTo("06:30")
            assertThat(habits[0].timeChanged).isTrue()
        }
    }

    @Test
    fun `la pestana AYER no muestra hora ni cambia de orden`() = runTest(dispatcher) {
        val (train, read) = seed()
        dates.set(dec(10))
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.yesterdayHabits.map { it.id }).containsExactly(train, read).inOrder()
        assertThat(vm.state.value.yesterdayHabits.all { it.time == null }).isTrue()
    }

    @Test
    fun `solo hoy guarda cada cambio al momento`() = runTest(dispatcher) {
        val (train, _) = seed()
        val vm = today()
        collect(vm.state)
        vm.openSolo(train)
        assertThat(vm.state.value.solo!!.title).isEqualTo("Solo hoy · Entrenar")
        assertThat(vm.state.value.solo!!.setting.minutesOptions.last()).isEqualTo(60)

        vm.setSoloMinutes(20)
        assertThat(repos.plan.observePlans().first()).containsExactly(DayPlan(train, dec(9), minutes = 20))
        assertThat(vm.state.value.habits.first { it.id == train }.subtitle).isEqualTo("Cuerpo · 20 min hoy")

        vm.setSoloTime(LocalTime(18, 0))
        assertThat(repos.plan.observePlans().first().single().startTime).isEqualTo(LocalTime(18, 0))
        assertThat(vm.state.value.solo!!.setting.timeChanged).isTrue()

        // Marcar congela los minutos del día.
        vm.toggle(train, dec(9), true)
        assertThat(db.activeLogs().single().minutes).isEqualTo(20)
        assertThat(vm.state.value.solo!!.done).isTrue()
    }

    @Test
    fun `quitar de hoy saca el habito de la lista y volver a hoy lo devuelve`() = runTest(dispatcher) {
        val (train, read) = seed()
        val vm = today()
        collect(vm.state)
        vm.openSolo(train)
        vm.toggleSoloSkip()
        vm.closeSolo()
        with(vm.state.value) {
            assertThat(habits.map { it.id }).containsExactly(read)
            assertThat(skipped.map { it.id }).containsExactly(train)
            assertThat(skippedOpen).isFalse()
            // Sigue exigido: la cuenta del día no cambia.
            assertThat(todayCount).isEqualTo("0/2")
        }
        vm.toggleSkippedList()
        assertThat(vm.state.value.skippedOpen).isTrue()

        vm.restore(train)
        with(vm.state.value) {
            assertThat(habits.map { it.id }).containsExactly(read, train).inOrder()
            assertThat(skipped).isEmpty()
            assertThat(skippedOpen).isFalse()
        }
    }

    @Test
    fun `editar habito desde solo hoy abre la hoja de siempre`() = runTest(dispatcher) {
        val (train, _) = seed()
        val vm = today()
        collect(vm.state)
        vm.openSolo(train)
        vm.editFromSolo()
        assertThat(vm.state.value.solo).isNull()
        assertThat(vm.state.value.editor!!.habitId).isEqualTo(train)
    }

    @Test
    fun `planifica hoy desaparece al confirmar el plan`() = runTest(dispatcher) {
        seed()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.planToday).isTrue()
        // LISTO del plan: guarda y marca el día como planificado.
        settings.markDayPlanned(dec(9), dec(9))
        assertThat(vm.state.value.planToday).isFalse()
    }

    @Test
    fun `planifica manana sale desde la hora de la noche`() = runTest(dispatcher) {
        seed()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.planTomorrow).isFalse()
        dates.setTime(LocalTime(21, 0))
        assertThat(vm.state.value.planTomorrow).isTrue()
        assertThat(vm.state.value.tomorrowDate).isEqualTo(dec(10))
        settings.markDayPlanned(dec(10), dec(9))
        assertThat(vm.state.value.planTomorrow).isFalse()
    }

    @Test
    fun `el protagonista del mes lleva su marca en Hoy y al quitarlo desaparece (D-039)`() = runTest(dispatcher) {
        val (train, read) = seed()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.habits.none { it.lead }).isTrue()
        repos.monthPlan.setLead(YearMonth(2026, 12), train)
        assertThat(vm.state.value.habits.single { it.lead }.id).isEqualTo(train)
        assertThat(vm.state.value.habits.single { it.id == read }.lead).isFalse()
        repos.monthPlan.setLead(YearMonth(2026, 12), null)
        assertThat(vm.state.value.habits.none { it.lead }).isTrue()
    }

    @Test
    fun `Codex 8_2 hallazgo 10 - el protagonista quitado de hoy conserva su marca en Quitados de hoy`() = runTest(dispatcher) {
        val (train, _) = seed()
        val vm = today()
        collect(vm.state)
        repos.monthPlan.setLead(YearMonth(2026, 12), train)
        repos.plan.save(DayPlan(train, dec(9), skipped = true))
        assertThat(vm.state.value.skipped.single().let { it.id to it.lead }).isEqualTo(train to true)
    }
}
