package com.isiteki.app.feature.month

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.MonthReflection
import com.isiteki.app.domain.repository.LifeMarkRepository
import com.isiteki.app.domain.repository.LifeMarkResult
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.rules.LifeMarkError
import com.isiteki.app.domain.rules.MonthCell
import com.isiteki.app.domain.rules.MonthHabitChoice
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.lifeMarkWeekIndex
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

// Mes al estilo del método y VIDA (D-031). Hábito de los tests: «Definir 3 prioridades», diario, 30 min.
@OptIn(ExperimentalCoroutinesApi::class)
class MonthViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun onboard(birthDate: LocalDate? = null): String {
        repos.profile.completeOnboarding(
            onboardingInput(habit = "Definir 3 prioridades", area = Area.MIND, birthDate = birthDate),
        )
        return repos.habit.observeHabits().first().single().habit.id
    }

    /** El 1 cumplido y revisado (7,5 h, «Primer día»); hoy el 4: el 2 cerrado y fallado, el 3 abierto. */
    private suspend fun firstDays(): String {
        val id = onboard()
        repos.log.setDone(id, dec(1), done = true)
        dates.set(dec(2))
        repos.review.confirm(ReviewDraft(dec(1), setOf(id), setOf(id), 7.5f, "Primer día", mood = 3))
        dates.set(dec(4))
        return id
    }

    private fun TestScope.monthViewModel(): MonthViewModel {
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
        )
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        return vm
    }

    @Test
    fun `la cuadricula pone los dias en filas con sus estados y el sueno en el dia en que se despierta`() = runTest(dispatcher) {
        firstDays()
        val s = monthViewModel().state.value

        assertThat(s.title).isEqualTo("DICIEMBRE 2026")
        assertThat(s.canGoNext).isFalse()
        assertThat(s.groups.map { it.label }).containsExactly("CUMPLIR SIEMPRE")
        assertThat(s.groups.single().columns.single().weekly).isNull()
        assertThat(s.days).hasSize(31)
        assertThat(s.days.take(5).map { it.cells.single() }).containsExactly(
            MonthCell.DONE,
            MonthCell.MISSED,
            MonthCell.PENDING,
            MonthCell.PENDING,
            MonthCell.FUTURE,
        ).inOrder()
        assertThat(s.days[3].isToday).isTrue()
        assertThat(s.todayIndex).isEqualTo(3)
        assertThat(s.days[5].endsWeek).isTrue() // domingo 6
        assertThat(s.days[8].let { "${it.number} ${it.letter}" }).isEqualTo("9 X")
        assertThat(s.sleep[1]).isEqualTo(7.5f) // noche del 1 al 2
        assertThat(s.daySheet).isNull()
    }

    @Test
    fun `la hoja del dia cuenta, muestra lo mejor del dia y solo marca con la ventana abierta`() = runTest(dispatcher) {
        val id = firstDays()
        val vm = monthViewModel()

        vm.openDay(0)
        with(vm.state.value.daySheet!!) {
            assertThat(tally).isEqualTo("1/1")
            assertThat(bestOfDay).isEqualTo("Primer día")
            assertThat(habits.single().markable).isFalse() // revisado: cerrado
        }
        vm.toggleDayHabit(id, done = false)
        assertThat(vm.state.value.days[0].cells.single()).isEqualTo(MonthCell.DONE)

        vm.openDay(2) // ayer, abierto
        assertThat(vm.state.value.daySheet!!.habits.single().markable).isTrue()
        vm.toggleDayHabit(id, done = true)
        advanceUntilIdle()
        assertThat(vm.state.value.days[2].cells.single()).isEqualTo(MonthCell.DONE)
        assertThat(vm.state.value.daySheet!!.tally).isEqualTo("1/1")

        vm.closeDay()
        assertThat(vm.state.value.daySheet).isNull()
    }

    @Test
    fun `lo mejor del dia solo se edita hoy y ayer abierto`() = runTest(dispatcher) {
        val id = firstDays()
        val vm = monthViewModel()
        val editable = vm.state.value.bestOfDay.filter { it.editable }.map { it.date }
        assertThat(editable).containsExactly(dec(3), dec(4))

        vm.saveBestOfDay(dec(2), "Tarde")
        vm.saveBestOfDay(dec(4), "  Terminé la API  ")
        advanceUntilIdle()
        assertThat(repos.dayNote.observeNotes().first().map { it.date to it.bestOfDay })
            .containsExactly(dec(1) to "Primer día", dec(4) to "Terminé la API")
        assertThat(vm.state.value.bestOfDay[3].text).isEqualTo("Terminé la API")

        // Confirmar la revisión de ayer lo cierra también aquí.
        repos.review.confirm(ReviewDraft(dec(3), emptySet(), setOf(id), null, null, mood = 3))
        advanceUntilIdle()
        assertThat(vm.state.value.bestOfDay.filter { it.editable }.map { it.date }).containsExactly(dec(4))
    }

    @Test
    fun `la hoja del habito da el porcentaje, las veces y los minutos y archiva con dos toques`() = runTest(dispatcher) {
        val id = firstDays()
        val vm = monthViewModel()

        vm.openHabitSheet(id)
        with(vm.state.value.habitSheet!!) {
            assertThat(title).isEqualTo("Definir 3 prioridades")
            assertThat(percent).isEqualTo("50 %") // el 1 sí, el 2 no; el 3 y el 4 siguen abiertos
            assertThat(times).isEqualTo("1")
            assertThat(minutes).isEqualTo("30 min")
            assertThat(canEdit).isTrue()
        }

        vm.archiveFromSheet()
        assertThat(vm.state.value.habitSheet!!.confirmArchive).isTrue()
        vm.archiveFromSheet()
        advanceUntilIdle()
        assertThat(vm.state.value.habitSheet).isNull()
        assertThat(vm.state.value.habits).isEmpty()
        assertThat(vm.state.value.archived.map { it.id }).containsExactly(id)
    }

    @Test
    fun `mantra y objetivos solo se tocan en el mes en curso`() = runTest(dispatcher) {
        val id = firstDays()
        val item = repos.habit.observeHabits().first().single()
        val prep = MonthPrep(YearMonth(2026, 12), null, listOf("Uno", "Dos"), listOf(MonthHabitChoice(id, true, draftOf(item, dec(4)))))
        repos.monthPlan.prepare(prep)
        val vm = monthViewModel()
        assertThat(vm.state.value.mantraEditable).isTrue()

        vm.saveMantra(YearMonth(2026, 12), "Una cosa a la vez.")
        vm.toggleGoal(0)
        advanceUntilIdle()
        with(vm.state.value) {
            assertThat(mantra).isEqualTo("Una cosa a la vez.")
            assertThat(goals.map { it.done }).containsExactly(true, false).inOrder()
        }

        vm.previousMonth()
        with(vm.state.value) {
            assertThat(title).isEqualTo("NOVIEMBRE 2026")
            assertThat(mantraEditable).isFalse()
            assertThat(goalsEditable).isFalse()
        }
        vm.saveMantra(YearMonth(2026, 11), "Otro")
        advanceUntilIdle()
        assertThat(repos.monthPlan.observePlans().first().map { it.month }).containsExactly(YearMonth(2026, 12))
    }

    @Test
    fun `en enero se vuelve a diciembre del año anterior y no se pasa del mes actual`() = runTest(dispatcher) {
        val id = onboard() // alta el 1/12/2026
        dates.set(LocalDate(2026, 12, 31))
        repos.log.setDone(id, LocalDate(2026, 12, 31), done = true)
        dates.set(LocalDate(2027, 1, 1))
        val vm = monthViewModel()
        assertThat(vm.state.value.title).isEqualTo("ENERO 2027")
        assertThat(vm.state.value.canGoNext).isFalse()

        vm.previousMonth()
        with(vm.state.value) {
            assertThat(title).isEqualTo("DICIEMBRE 2026")
            assertThat(canGoNext).isTrue()
            assertThat(days[30].cells.single()).isEqualTo(MonthCell.DONE)
        }
        vm.nextMonth()
        assertThat(vm.state.value.title).isEqualTo("ENERO 2027")
    }

    @Test
    fun `habitos del mes crea desde la hoja y marca lo que cambia mas adelante`() = runTest(dispatcher) {
        dates.set(dec(26))
        val id = onboard()
        val vm = monthViewModel()
        assertThat(vm.state.value.prepareLabel).isEqualTo("PREPARA ENERO ›")

        vm.openNewHabit()
        vm.updateEditor(vm.state.value.editor!!.draft.copy(name = "Leer"))
        vm.saveEditor()
        advanceUntilIdle()
        assertThat(vm.state.value.editor).isNull()
        assertThat(vm.state.value.habits.map { it.title }).containsExactly("Definir 3 prioridades", "Leer").inOrder()

        val item = repos.habit.observeHabits().first().single { it.habit.id == id }
        val keep = MonthHabitChoice(id, true, draftOf(item, dec(26)).copy(minutes = 45))
        val leer = repos.habit.observeHabits().first().single { it.habit.title == "Leer" }
        val out = MonthHabitChoice(leer.habit.id, false, draftOf(leer, dec(26)))
        repos.monthPlan.prepare(MonthPrep(YearMonth(2027, 1), null, emptyList(), listOf(keep, out)))
        advanceUntilIdle()
        with(vm.state.value) {
            assertThat(prepareLabel).isNull()
            assertThat(habits.map { it.upcoming }).containsExactly("desde el 1 ENE", "fuera desde el 1 ENE").inOrder()
        }
    }

    @Test
    fun `vida sin fecha de nacimiento, en modo duro y en modo normal`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(4))
        val vm = monthViewModel()
        vm.selectTab(MonthTab.LIFE)
        assertThat(vm.state.value.tab).isEqualTo(MonthTab.LIFE)
        assertThat(vm.state.value.life.hasBirth).isFalse()

        repos.profile.updateBirthDate(LocalDate(1993, 6, 15))
        advanceUntilIdle()
        with(vm.state.value.life) {
            assertThat(hasBirth).isTrue()
            assertThat(total).isEqualTo(4160)
            assertThat(lived).isEqualTo(1746)
            assertThat(current).isEqualTo(1746)
            assertThat(summary).isEqualTo("SEMANA 1.747 DE 4.160 · 41,9 %")
            assertThat(line).isEqualTo("Esta semana no vuelve.")
        }

        settings.setHardMode(false)
        advanceUntilIdle()
        assertThat(vm.state.value.life.line).isEqualTo("Te quedan 2.413 semanas.")
        assertThat(LocalSettings().hardMode).isTrue() // modo duro por defecto
    }

    @Test
    fun `PREPARA sale del 25 al 7 y desaparece tras LISTO`() = runTest(dispatcher) {
        dates.set(dec(24))
        val id = onboard()
        val vm = monthViewModel()
        assertThat(vm.state.value.prepareLabel).isNull()

        dates.set(dec(25))
        advanceUntilIdle()
        assertThat(vm.state.value.prepare).isEqualTo(YearMonth(2027, 1))
        assertThat(vm.state.value.prepareLabel).isEqualTo("PREPARA ENERO ›")

        dates.set(LocalDate(2027, 1, 7))
        advanceUntilIdle()
        assertThat(vm.state.value.prepareLabel).isEqualTo("PREPARA ENERO ›")
        dates.set(LocalDate(2027, 1, 8))
        advanceUntilIdle()
        assertThat(vm.state.value.prepareLabel).isNull()

        dates.set(LocalDate(2027, 1, 6))
        advanceUntilIdle()
        val item = repos.habit.observeHabits().first().single()
        val keep = MonthHabitChoice(id, true, draftOf(item, LocalDate(2027, 1, 6)))
        repos.monthPlan.prepare(MonthPrep(YearMonth(2027, 1), null, emptyList(), listOf(keep)))
        advanceUntilIdle()
        assertThat(vm.state.value.prepare).isNull()
        assertThat(vm.state.value.prepareLabel).isNull()
    }

    // ---- Reflexión y protagonista (D-039) ----

    @Test
    fun `el protagonista se elige en el mes en curso, su columna brilla y NINGUNO lo quita`() = runTest(dispatcher) {
        val id = onboard()
        val vm = monthViewModel()
        with(vm.state.value) {
            assertThat(lead).isNull()
            assertThat(leadEditable).isTrue()
        }
        vm.openLeadPicker()
        assertThat(vm.state.value.leadChoices.map { it.id }).containsExactly(id)
        vm.setLead(id)
        with(vm.state.value) {
            assertThat(leadPicker).isFalse()
            assertThat(lead?.title).isEqualTo("Definir 3 prioridades")
            assertThat(groups.flatMap { it.columns }.single().lead).isTrue()
        }
        vm.setLead(null)
        assertThat(vm.state.value.lead).isNull()
        assertThat(vm.state.value.groups.flatMap { it.columns }.single().lead).isFalse()
    }

    @Test
    fun `un mes pasado muestra su reflexion y su protagonista sin poder cambiarlo`() = runTest(dispatcher) {
        val id = onboard()
        repos.monthPlan.setLead(YearMonth(2026, 12), id)
        dates.set(dec(26))
        repos.monthPlan.prepare(
            MonthPrep(
                YearMonth(2027, 1),
                mantra = null,
                goals = emptyList(),
                habits = repos.habit.observeHabits().first().map { MonthHabitChoice(it.habit.id, true, draftOf(it, dec(26))) },
                reflection = MonthReflection(7, 5, 8),
            ),
        )
        dates.set(LocalDate(2027, 1, 10))
        val vm = monthViewModel()
        vm.previousMonth()
        with(vm.state.value) {
            assertThat(title).isEqualTo("DICIEMBRE 2026")
            assertThat(reflection).isEqualTo("[FOCO 7 · ENERGÍA 5 · AVANCE 8]")
            assertThat(lead?.id).isEqualTo(id)
            assertThat(leadEditable).isFalse()
        }
        vm.openLeadPicker()
        assertThat(vm.state.value.leadPicker).isFalse()
        vm.nextMonth()
        assertThat(vm.state.value.reflection).isNull()
        assertThat(vm.state.value.lead).isNull()
    }

    @Test
    fun `VIDA - tocar una semana, marcar una fecha, ver su contorno y su linea, y borrarla (D-039)`() = runTest(dispatcher) {
        val birth = LocalDate(1995, 6, 15)
        onboard(birthDate = birth)
        val vm = monthViewModel()
        val week = lifeMarkWeekIndex(birth, LocalDate(2027, 3, 12))
        vm.marks.selectWeek(week)
        with(vm.state.value.life) {
            assertThat(selected).isEqualTo(week)
            assertThat(selectedTitle).isEqualTo("SEMANA 1.657 · 08/03/2027")
            assertThat(selectedMarks).isEmpty()
        }
        vm.marks.openNew()
        assertThat(vm.state.value.life.editor?.date).isEqualTo(LocalDate(2027, 3, 8))
        assertThat(vm.state.value.life.editor?.canSave).isFalse()
        vm.marks.setDate(LocalDate(2027, 3, 12))
        vm.marks.setLabel("Cumpleaños de mamá")
        vm.marks.save()
        with(vm.state.value.life) {
            assertThat(editor).isNull()
            assertThat(marked).containsExactly(week)
            assertThat(selectedMarks.map { it.line }).containsExactly("[12/03/2027 · Cumpleaños de mamá]")
        }
        val id = vm.state.value.life.selectedMarks.single().id
        vm.marks.open(id)
        assertThat(vm.state.value.life.editor?.label).isEqualTo("Cumpleaños de mamá")
        vm.marks.delete()
        assertThat(vm.state.value.life.editor?.confirmDelete).isTrue()
        vm.marks.delete()
        with(vm.state.value.life) {
            assertThat(marked).isEmpty()
            assertThat(selectedMarks).isEmpty()
        }
        // Tocar otra vez la misma semana la deja sin elegir.
        vm.marks.selectWeek(week)
        assertThat(vm.state.value.life.selected).isNull()
    }

    @Test
    fun `VIDA - una etiqueta de mas de 30 se recorta al escribir y una fecha fuera del horizonte no se guarda`() = runTest(dispatcher) {
        val birth = LocalDate(1995, 6, 15)
        onboard(birthDate = birth)
        val vm = monthViewModel()
        vm.marks.selectWeek(0)
        vm.marks.openNew()
        vm.marks.setLabel("a".repeat(40))
        assertThat(vm.state.value.life.editor?.label).hasLength(30)
        vm.marks.setDate(LocalDate(1990, 1, 1))
        assertThat(vm.state.value.life.editor?.canSave).isFalse()
        assertThat(vm.state.value.life.editor?.error).isEqualTo("Elige una fecha dentro de tu vida en semanas.")
        vm.marks.save()
        assertThat(repos.lifeMark.observeMarks().first()).isEmpty()
    }

    // ---- Regresiones de Codex 8.2 ----

    @Test
    fun `Codex 8_2 hallazgo 5 - las marcas que quedan fuera al acortar el horizonte se listan y se pueden borrar`() = runTest(dispatcher) {
        val birth = LocalDate(1995, 6, 15)
        onboard(birthDate = birth)
        repos.lifeMark.add(LocalDate(2060, 1, 1), "A los 64")
        val vm = monthViewModel()
        assertThat(vm.state.value.life.outsideMarks).isEmpty()
        repos.profile.updateLifeHorizon(50)
        val outside = vm.state.value.life.outsideMarks.single()
        assertThat(outside.line).isEqualTo("[01/01/2060 · A los 64]")
        assertThat(vm.state.value.life.marked).isEmpty()
        vm.marks.open(outside.id)
        assertThat(vm.state.value.life.editor?.label).isEqualTo("A los 64")
        vm.marks.delete()
        vm.marks.delete()
        assertThat(vm.state.value.life.outsideMarks).isEmpty()
        assertThat(repos.lifeMark.observeMarks().first()).isEmpty()
    }

    @Test
    fun `Codex 8_2 hallazgo 6 - sin tocar el lienzo se elige la semana actual y se llega a MARCAR FECHA`() = runTest(dispatcher) {
        onboard(birthDate = LocalDate(1995, 6, 15))
        val vm = monthViewModel()
        vm.marks.selectCurrentWeek()
        val life = vm.state.value.life
        assertThat(life.selected).isEqualTo(life.current)
        vm.marks.openNew()
        assertThat(vm.state.value.life.editor).isNotNull()
    }

    @Test
    fun `Codex 8_2 hallazgo 7 - si Room rechaza el guardado el borrador sigue abierto con el motivo y el reintento guarda`() = runTest(
        dispatcher,
    ) {
        onboard(birthDate = LocalDate(1995, 6, 15))
        var fail = true
        val flaky = object : LifeMarkRepository by repos.lifeMark {
            override suspend fun add(date: LocalDate, label: String): LifeMarkResult =
                if (fail) {
                    fail = false
                    LifeMarkResult.Invalid(setOf(LifeMarkError.TOO_MANY))
                } else {
                    repos.lifeMark.add(date, label)
                }
        }
        val vm = MonthViewModel(dates, repos.journal, repos.plan, repos.monthPlan, repos.dayNote, repos.log, repos.habit, settings, flaky)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        vm.marks.selectWeek(100)
        vm.marks.openNew()
        vm.marks.setLabel("Viaje")
        vm.marks.save()
        with(vm.state.value.life.editor!!) {
            assertThat(label).isEqualTo("Viaje")
            assertThat(error).isEqualTo("Ya tienes 100 fechas. Borra una.")
            assertThat(saving).isFalse()
        }
        vm.marks.save()
        assertThat(vm.state.value.life.editor).isNull()
        assertThat(repos.lifeMark.observeMarks().first().single().label).isEqualTo("Viaje")
    }
}
