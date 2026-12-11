package com.isiteki.app.feature.prepare

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.MonthReflection
import com.isiteki.app.domain.rules.MonthHabitChoice
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.prepareMonthOffer
import com.isiteki.app.navigation.Routes
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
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

// «Prepara el mes» (D-031). Hoy = sábado 26 de diciembre de 2026: se prepara enero de 2027.
@OptIn(ExperimentalCoroutinesApi::class)
class PrepareViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(26))
    private val repos = db.repositories(dates)
    private val jan = YearMonth(2027, 1)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** «Entrenar», diario, 30 min. Devuelve su id. */
    private suspend fun onboard(): String {
        repos.profile.completeOnboarding(onboardingInput(area = Area.BODY))
        return repos.habit.observeHabits().first().single().habit.id
    }

    private fun TestScope.prepare(month: YearMonth = jan): PrepareViewModel {
        val handle = SavedStateHandle(mapOf(Routes.PREPARE_MONTH_ARG to month.toString()))
        val vm = PrepareViewModel(handle, repos.monthPlan)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        return vm
    }

    private fun PrepareViewModel.add(name: String) {
        openNewHabit()
        updateEditor(state.value.editor!!.draft.copy(name = name))
        saveEditor()
    }

    @Test
    fun `se abre con los habitos activos, el contador y el mantra del mes en curso como sugerencia`() = runTest(dispatcher) {
        onboard()
        repos.monthPlan.setMantra(YearMonth(2026, 12), "Una cosa a la vez.")
        val s = prepare().state.value

        assertThat(s.title).isEqualTo("Prepara enero")
        assertThat(s.label).isEqualTo("ENERO 2027")
        assertThat(s.mantra).isEmpty()
        assertThat(s.mantraHint).isEqualTo("Una cosa a la vez.")
        assertThat(s.goals).containsExactly("", "", "").inOrder()
        assertThat(s.habits.map { it.title to it.keep }).containsExactly("Entrenar" to true)
        assertThat(s.counter).isEqualTo("1 hábito · 30 min de media al día")
        assertThat(s.crowded).isFalse()
        assertThat(s.canFinish).isTrue()
    }

    @Test
    fun `al volver a preparar se abre con lo ya preparado`() = runTest(dispatcher) {
        val id = onboard()
        val item = repos.habit.observeHabits().first().single()
        val keep = MonthHabitChoice(id, true, draftOf(item, dec(26)).copy(minutes = 45))
        repos.monthPlan.prepare(MonthPrep(jan, "Enero", listOf("Uno", null, null), listOf(keep)))
        val s = prepare().state.value

        assertThat(s.mantra).isEqualTo("Enero")
        assertThat(s.goals).containsExactly("Uno", "", "").inOrder()
        assertThat(s.habits.single().detail).contains("45 min")
        assertThat(s.counter).isEqualTo("1 hábito · 45 min de media al día")
    }

    @Test
    fun `con mas de 6 avisa en gris sin bloquear y con menos de 1 bloquea LISTO`() = runTest(dispatcher) {
        val id = onboard()
        val vm = prepare()
        listOf("Leer", "Meditar", "Correr", "Escribir", "Cocinar").forEach { vm.add(it) }
        assertThat(vm.state.value.crowded).isFalse()
        vm.add("Llamar")
        with(vm.state.value) {
            assertThat(habits).hasSize(7)
            assertThat(habits.last().isNew).isTrue()
            assertThat(counter).isEqualTo("7 hábitos · 3 h 30 min de media al día")
            assertThat(crowded).isTrue()
            assertThat(canFinish).isTrue()
        }

        // FUERA en un nuevo lo saca de la lista; en uno existente lo deja en FUERA.
        vm.state.value.habits.filter { it.isNew }.forEach { _ -> vm.toggleKeep(addedKey(0)) }
        vm.toggleKeep(id)
        with(vm.state.value) {
            assertThat(habits.map { it.keep }).containsExactly(false)
            assertThat(counter).isEqualTo("0 hábitos · 0 min de media al día")
            assertThat(canFinish).isFalse()
            assertThat(error).isEqualTo("Deja al menos 1 hábito.")
        }
        vm.done()
        advanceUntilIdle()
        assertThat(repos.monthPlan.observePlans().first()).isEmpty()
    }

    @Test
    fun `editar un habito cambia solo el formulario hasta LISTO`() = runTest(dispatcher) {
        val id = onboard()
        val vm = prepare()
        vm.openHabit(id)
        assertThat(vm.state.value.editor!!.canArchive).isFalse()
        vm.updateEditor(vm.state.value.editor!!.draft.copy(minutes = 60))
        vm.saveEditor()
        assertThat(vm.state.value.counter).isEqualTo("1 hábito · 1 h de media al día")
        assertThat(repos.habit.observeHabits().first().single().habit.minutes).isEqualTo(30)
    }

    @Test
    fun `LISTO guarda, vuelve con el aviso y la oferta desaparece`() = runTest(dispatcher) {
        onboard()
        val vm = prepare()
        assertThat(prepareMonthOffer(dec(26), repos.monthPlan.observePlans().first())).isEqualTo(jan)
        vm.setMantra("Una cosa a la vez.")
        vm.setGoal(1, "Terminar la API")
        vm.add("Leer")
        vm.done()
        advanceUntilIdle()

        assertThat(vm.state.value.finished).isEqualTo("Enero preparado.")
        assertThat(vm.state.value.canFinish).isFalse()
        val plan = repos.monthPlan.observePlans().first().single()
        assertThat(plan.mantra).isEqualTo("Una cosa a la vez.")
        assertThat(plan.goals.map { it.slot to it.text }).containsExactly(1 to "Terminar la API")
        assertThat(prepareMonthOffer(dec(26), listOf(plan))).isNull()
        // El nuevo empieza el día 1: existe, con su alta en enero.
        assertThat(
            repos.habit.observeHabits().first().single {
                it.habit.title == "Leer"
            }.habit.createdOn.toString(),
        ).isEqualTo("2027-01-01")
    }

    @Test
    fun `un formulario abierto antes de otra preparacion da STALE y se vuelve a abrir`() = runTest(dispatcher) {
        onboard()
        val first = prepare()
        val second = prepare()
        first.setMantra("Primero")
        first.done()
        advanceUntilIdle()

        second.setMantra("Segundo")
        second.done()
        advanceUntilIdle()
        with(second.state.value) {
            assertThat(stale).isTrue()
            assertThat(error).isEqualTo("El mes ya se preparó después. Vuelve a abrirlo.")
            assertThat(canFinish).isFalse()
            assertThat(finished).isNull()
        }
        assertThat(repos.monthPlan.observePlans().first().single().mantra).isEqualTo("Primero")

        second.reload()
        advanceUntilIdle()
        with(second.state.value) {
            assertThat(stale).isFalse()
            assertThat(error).isNull()
            assertThat(mantra).isEqualTo("Primero")
            assertThat(canFinish).isTrue()
        }
    }

    @Test
    fun `fuera del 25 al 7 no hay formulario`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(20))
        with(prepare().state.value) {
            assertThat(loading).isFalse()
            assertThat(unavailable).isTrue()
            assertThat(canFinish).isFalse()
        }
    }

    @Test
    fun `segunda pasada 4 - si al guardar ya no toca preparar el mes, el formulario pasa a VOLVER A MES`() = runTest(dispatcher) {
        onboard()
        dates.set(LocalDate(2027, 1, 7))
        val vm = prepare()
        assertThat(vm.state.value.canFinish).isTrue()
        // Abierto el 7 y guardado el 8: el dominio responde MONTH_NOT_PREPARABLE.
        dates.set(LocalDate(2027, 1, 8))
        vm.done()
        advanceUntilIdle()

        with(vm.state.value) {
            assertThat(unavailable).isTrue()
            assertThat(stale).isFalse()
            assertThat(canFinish).isFalse()
            assertThat(finished).isNull()
        }
        assertThat(repos.monthPlan.observePlans().first()).isEmpty()
    }

    // ---- Reflexión y protagonista (D-039) ----

    @Test
    fun `al preparar el mes siguiente el primer paso es la reflexion y SALTAR pasa al formulario sin guardarla`() = runTest(dispatcher) {
        onboard()
        val vm = prepare()
        with(vm.state.value) {
            assertThat(reflectionStep).isTrue()
            assertThat(reflection?.label).isEqualTo("CIERRA DICIEMBRE")
            assertThat(reflection?.values?.values?.toSet()).containsExactly(null)
        }
        vm.setReflection(ReflectionField.FOCUS, 7)
        vm.skipReflection()
        assertThat(vm.state.value.reflectionStep).isFalse()
        assertThat(vm.state.value.reflection?.summary).isEqualTo("Sin reflexión.")
        vm.done()
        advanceUntilIdle()
        assertThat(repos.monthPlan.observePlans().first().firstOrNull { it.month == YearMonth(2026, 12) }?.reflection).isNull()
    }

    @Test
    fun `la reflexion rellenada se guarda en diciembre y tocar el mismo valor lo quita`() = runTest(dispatcher) {
        onboard()
        val vm = prepare()
        vm.setReflection(ReflectionField.FOCUS, 7)
        vm.setReflection(ReflectionField.ENERGY, 5)
        vm.setReflection(ReflectionField.ENERGY, 5)
        vm.setReflection(ReflectionField.PROGRESS, 8)
        vm.finishReflection()
        assertThat(vm.state.value.reflection?.summary).isEqualTo("[FOCO 7 · ENERGÍA — · AVANCE 8]")
        vm.openReflection()
        assertThat(vm.state.value.reflectionStep).isTrue()
        vm.finishReflection()
        vm.done()
        advanceUntilIdle()
        val december = repos.monthPlan.observePlans().first().single { it.month == YearMonth(2026, 12) }
        assertThat(december.reflection).isEqualTo(MonthReflection(7, null, 8))
    }

    @Test
    fun `preparar el mes en curso no ofrece la reflexion`() = runTest(dispatcher) {
        onboard()
        dates.set(LocalDate(2027, 1, 3))
        val s = prepare().state.value
        assertThat(s.reflection).isNull()
        assertThat(s.reflectionStep).isFalse()
    }

    @Test
    fun `el protagonista se elige con un toque, se quita con otro y FUERA lo quita`() = runTest(dispatcher) {
        val train = onboard()
        val vm = prepare()
        vm.skipReflection()
        assertThat(vm.state.value.leadOptions.map { it.title to it.selected }).containsExactly("Entrenar" to false)
        vm.toggleLead(train)
        assertThat(vm.state.value.leadOptions.single().selected).isTrue()
        vm.toggleLead(train)
        assertThat(vm.state.value.leadOptions.single().selected).isFalse()
        vm.toggleLead(train)
        vm.add("Leer")
        vm.toggleKeep(train)
        assertThat(vm.state.value.leadOptions).isEmpty()
        vm.toggleKeep(train)
        assertThat(vm.state.value.leadOptions.single { it.id == train }.selected).isFalse()
        vm.toggleLead(train)
        vm.done()
        advanceUntilIdle()
        assertThat(repos.monthPlan.observePlans().first().single { it.month == jan }.leadHabitId).isEqualTo(train)
    }

    @Test
    fun `Codex 8_2 hallazgo 4 - al reabrir, SALTAR conserva la reflexion guardada y vaciarla la borra`() = runTest(dispatcher) {
        onboard()
        val first = prepare()
        first.setReflection(ReflectionField.FOCUS, 7)
        first.finishReflection()
        first.done()
        advanceUntilIdle()

        val skip = prepare()
        assertThat(skip.state.value.reflection?.values?.get(ReflectionField.FOCUS)).isEqualTo(7)
        skip.skipReflection()
        assertThat(skip.state.value.reflection?.summary).isEqualTo("[FOCO 7 · ENERGÍA — · AVANCE —]")
        skip.done()
        advanceUntilIdle()
        assertThat(repos.monthPlan.observePlans().first().single { it.month == YearMonth(2026, 12) }.reflection)
            .isEqualTo(MonthReflection(focus = 7))

        val clear = prepare()
        clear.setReflection(ReflectionField.FOCUS, 7)
        clear.finishReflection()
        assertThat(clear.state.value.reflection?.summary).isEqualTo("Sin reflexión.")
        clear.done()
        advanceUntilIdle()
        assertThat(repos.monthPlan.observePlans().first().single { it.month == YearMonth(2026, 12) }.reflection).isNull()
    }
}
