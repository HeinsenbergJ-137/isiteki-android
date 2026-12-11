package com.isiteki.app.feature.month

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.DayHeatKind
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.MonthCell
import com.isiteki.app.testing.EVERY_DAY
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeSettings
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
import kotlinx.datetime.YearMonth
import org.junit.After
import org.junit.Before
import org.junit.Test

// Mes de un vistazo (D-040): pestañas, SEMANA, MES y HÁBITOS. Alta el martes 1 de diciembre de 2026.
@OptIn(ExperimentalCoroutinesApi::class)
class MonthGlanceViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** «Entrenar» (diario, 30 min) y «Leer» (2 veces por semana, 20 min, Mente). */
    private suspend fun onboard(): Pair<String, String> {
        repos.profile.completeOnboarding(onboardingInput())
        repos.habit.create(HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.TimesPerWeek(2)))
        val all = repos.habit.observeHabits().first().map { it.habit }
        return all.first { it.title == "Entrenar" }.id to all.first { it.title == "Leer" }.id
    }

    /** Marca [id] cada uno de [days] con el reloj en ese día (la ventana de registro lo exige), y vuelve a [today]. */
    private suspend fun mark(id: String, days: List<Int>, today: Int) {
        days.forEach { d ->
            dates.set(dec(d))
            repos.log.setDone(id, dec(d), done = true)
        }
        dates.set(dec(today))
    }

    private fun TestScope.monthViewModel(handle: SavedStateHandle = SavedStateHandle()): MonthViewModel {
        val vm = MonthViewModel(
            dates,
            repos.journal,
            repos.plan,
            repos.monthPlan,
            repos.dayNote,
            repos.log,
            repos.habit,
            settings,
            repos.lifeMark,
            handle,
        )
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        return vm
    }

    @Test
    fun `se abre en SEMANA y la pestaña sobrevive a recrear la pantalla`() = runTest(dispatcher) {
        onboard()
        val handle = SavedStateHandle()
        val vm = monthViewModel(handle)
        assertThat(vm.state.value.tab).isEqualTo(MonthTab.WEEK)
        vm.selectTab(MonthTab.HABITS) // lo que hace `focusHabits` al llegar desde Hoy o Ajustes
        assertThat(monthViewModel(handle).state.value.tab).isEqualTo(MonthTab.HABITS)
    }

    @Test
    fun `SEMANA - resumen, linea del sistema, compromisos con lo que falta primero y no pasa de la semana actual`() =
        runTest(dispatcher) {
            val (train, read) = onboard()
            mark(train, listOf(7, 8), today = 9) // miércoles
            mark(read, listOf(8, 9), today = 9)
            val week = monthViewModel().state.value.week
            assertThat(week.title).isEqualTo("SEMANA 7–13 DIC")
            assertThat(week.canGoNext).isFalse()
            assertThat(week.canGoPrevious).isTrue()
            // Entrenar 2 de 7 y Leer 2 de 2: 4 de 9 = 44 %; faltan 3 para el 70 %.
            assertThat(week.summary.map { it.value }).containsExactly("44 %", "1 h 40 min", "3 días").inOrder()
            assertThat(week.summary[2].label).isEqualTo("RACHA · ESCUDO ■")
            assertThat(week.nextStep).isEqualTo("Con 3 hábitos más, esta semana cuenta.")
            assertThat(week.commitments.map { it.title to it.counter }).containsExactly("Entrenar" to "2/7", "Leer" to "2/2").inOrder()
            assertThat(week.commitments.first().cells.take(3)).containsExactly(MonthCell.DONE, MonthCell.DONE, MonthCell.PENDING).inOrder()
            assertThat(week.todayIndex).isEqualTo(2)
            assertThat(week.days.map { it.kind }.take(3)).containsExactly(DayHeatKind.FULL, DayHeatKind.FULL, DayHeatKind.EMPTY).inOrder()
        }

    @Test
    fun `SEMANA - la anterior se ve hasta la primera semana con la app y ahi para`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(9))
        val vm = monthViewModel()
        vm.previousWeek()
        with(vm.state.value.week) {
            assertThat(title).isEqualTo("SEMANA 30 NOV–6 DIC")
            assertThat(canGoPrevious).isFalse() // la primera con la app
            assertThat(days.first().kind).isEqualTo(DayHeatKind.BEFORE_APP)
            assertThat(nextStep).isEqualTo("Semana no contada.")
        }
        vm.previousWeek()
        assertThat(vm.state.value.week.title).isEqualTo("SEMANA 30 NOV–6 DIC")
        vm.nextWeek()
        assertThat(vm.state.value.week.title).isEqualTo("SEMANA 7–13 DIC")
    }

    @Test
    fun `SEMANA - con el escudo gastado en la semana sale vacio`() = runTest(dispatcher) {
        val (train, _) = onboard()
        mark(train, listOf(1, 2, 3, 5, 6, 7, 8), today = 9) // el jueves 4 se cierra sin marcar: lo salva el escudo
        val vm = monthViewModel()
        vm.previousWeek()
        assertThat(vm.state.value.week.summary[2].label).isEqualTo("RACHA ACTUAL · ESCUDO □") // semana pasada: la racha es la de hoy
    }

    @Test
    fun `MES - resumen, calendario con hoy y huecos, semanas, horas por area y la linea del sistema`() = runTest(dispatcher) {
        val (train, read) = onboard()
        mark(train, (1..8).toList(), today = 9)
        mark(read, listOf(8), today = 9)
        val vm = monthViewModel()
        vm.selectTab(MonthTab.MONTH)
        with(vm.state.value.overview) {
            assertThat(summary.map { it.value }).containsExactly("100 %", "4 h 20 min", "—").inOrder()
            assertThat(leadingBlanks).isEqualTo(1) // el 1 de diciembre es martes
            assertThat(heat).hasSize(31)
            assertThat(heat[8].isToday).isTrue()
            assertThat(heat[0].description).isEqualTo("1 de diciembre, 1 de 1")
            assertThat(weeks.map { it.label }).containsExactly("S1", "S2", "S3", "S4").inOrder()
            assertThat(hours.bars.first().area).isEqualTo("Cuerpo")
            assertThat(hours.closest).isEqualTo("Cuerpo: faltan 1 h para NV 2 · E")
            assertThat(nextStep).isEqualTo("Hoy llevas 0 de 1. Con 4 hábitos más, esta semana cuenta.")
            assertThat(comparison).isNull() // noviembre sin datos
        }
    }

    @Test
    fun `HABITOS - tarjetas por tipo con su contador y la vista elegida se recuerda`() = runTest(dispatcher) {
        val (train, read) = onboard()
        mark(train, listOf(1), today = 9)
        mark(read, listOf(8), today = 9)
        val vm = monthViewModel()
        with(vm.state.value) {
            assertThat(cards.map { it.label }).containsExactly("CUMPLIR SIEMPRE · 1", "ME GUSTARÍA · 1").inOrder()
            val entrenar = cards.first().cards.single()
            assertThat(entrenar.counter).isEqualTo("1 de 7") // del 1 al 7 cerrados; el 8 abierto sin marcar no cuenta
            assertThat(entrenar.detail).isEqualTo("Cuerpo · 30 min · todos los días · 30 min este mes")
            assertThat(entrenar.strip).hasSize(31)
            assertThat(entrenar.todayIndex).isEqualTo(8)
            assertThat(cards.last().cards.single().counter).isEqualTo("1 de 2 · semana")
            assertThat(habitsGrid).isFalse()
        }
        vm.setHabitsGrid(true)
        advanceUntilIdle()
        assertThat(vm.state.value.habitsGrid).isTrue()
        assertThat(settings.observe().first().habitsGrid).isTrue()
    }

    @Test
    fun `HABITOS - reordenar un grupo solo mueve los suyos, en sus mismas posiciones`() = runTest(dispatcher) {
        val (train, _) = onboard()
        repos.habit.create(HabitDraft("Correr", Area.BODY, HabitType.NON_NEGOTIABLE, 30, Cadence.Days(EVERY_DAY)))
        val vm = monthViewModel()
        val ids = vm.state.value.cards.first().cards.map { it.id }
        assertThat(ids.first()).isEqualTo(train)
        vm.reorderGroup(ids.reversed())
        advanceUntilIdle()
        val order = repos.habit.observeHabits().first().sortedBy { it.habit.sortOrder }.map { it.habit.title }
        // Antes: Entrenar, Leer, Correr. «Leer» (otro tipo) no se mueve aunque esté entre los dos.
        assertThat(order).containsExactly("Correr", "Leer", "Entrenar").inOrder()
    }

    @Test
    fun `hoja del dia - un registro que ya hizo un aviso no se celebra otra vez`() = runTest(dispatcher) {
        val (train, _) = onboard()
        val vm = monthViewModel()
        vm.day.open(dec(1))
        repos.log.setDone(train, dec(1), done = true) // lo marca el aviso mientras la hoja está abierta
        vm.day.toggle(train, done = true) // la hoja aún lo veía sin marcar
        advanceUntilIdle()
        assertThat(vm.state.value.notice).isNull()
        assertThat(repos.log.observeLogs().first().count { it.habitId == train }).isEqualTo(1)
    }

    @Test
    fun `hoja del dia - un semanal hecho cuenta en el total del dia`() = runTest(dispatcher) {
        val (train, read) = onboard()
        mark(train, listOf(8), today = 9)
        mark(read, listOf(8), today = 9)
        val vm = monthViewModel()
        vm.day.open(dec(8))
        assertThat(vm.state.value.daySheet!!.tally).isEqualTo("2 DE 2 · 50 min")
    }

    @Test
    fun `hoja del habito en un mes pasado - no cambia el protagonista del actual, y las tarjetas siguen en el mes en curso`() =
        runTest(dispatcher) {
            val (train, _) = onboard()
            repos.monthPlan.setLead(YearMonth(2026, 12), train)
            dates.set(LocalDate(2027, 1, 10))
            val vm = monthViewModel()
            vm.previousMonth()
            vm.openHabitSheet(train)
            with(vm.state.value.habitSheet!!) {
                assertThat(lead).isTrue() // el de diciembre
                assertThat(canLead).isFalse()
            }
            vm.toggleLeadFromSheet()
            advanceUntilIdle()
            val plans = repos.monthPlan.observePlans().first()
            assertThat(plans.single { it.month == YearMonth(2026, 12) }.leadHabitId).isEqualTo(train)
            assertThat(plans.none { it.month == YearMonth(2027, 1) && it.leadHabitId != null }).isTrue()
            with(vm.state.value.cards.first().cards.single()) {
                assertThat(todayIndex).isEqualTo(9) // enero, aunque la cuadrícula muestre diciembre
                assertThat(lead).isFalse()
            }
        }
}
