package com.isiteki.app.feature.character

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.local.MilestoneEntity
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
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
import org.junit.After
import org.junit.Before
import org.junit.Test

// Personaje frente al yo futuro (D-033). Perfil del 1 de diciembre con «Definir 3 prioridades»
// (Mente, 30 min, diario).
@OptIn(ExperimentalCoroutinesApi::class)
class CharacterViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun onboard(): String {
        repos.profile.completeOnboarding(onboardingInput(habit = "Definir 3 prioridades", area = Area.MIND))
        return repos.habit.observeHabits().first().single().habit.id
    }

    private fun TestScope.viewModel(): CharacterViewModel {
        val vm = CharacterViewModel(repos.journal, repos.profile, repos.milestone)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        return vm
    }

    @Test
    fun `personaje refleja nivel global y areas reales sin repetir el nombre del area`() = runTest(dispatcher) {
        val id = onboard()
        val vm = viewModel()
        repos.log.setDone(id, dec(1), done = true)
        advanceUntilIdle()

        val s = vm.state.value
        assertThat(s.level).isEqualTo(1)
        assertThat(s.particles).isEqualTo(0)
        assertThat(s.hoursTitle).isEqualTo("TUS HORAS · 0,5 h en total")
        assertThat(s.areas.map { it.area }).containsExactlyElementsIn(Area.entries).inOrder()
        assertThat(s.areas.first { it.area == Area.MIND }.progressText).isEqualTo("0,5 h · te faltan 4,5 h para el 2")
        assertThat(s.areas.first { it.area == Area.BODY }.progressText).isEqualTo("0 h · te faltan 5 h para el 2")
        assertThat(s.records).isEqualTo("RÉCORD DE RACHA 1 · MEJOR SEMANA — · SEMANAS QUE CONTARON 0")
    }

    @Test
    fun `sin perfil ni registros el personaje empieza en nivel 1`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        with(vm.state.value) {
            assertThat(loading).isFalse()
            assertThat(level).isEqualTo(1)
            assertThat(hoursTitle).isEqualTo("TUS HORAS · 0 h en total")
            assertThat(future).isNull()
            assertThat(areas.map { it.level }.toSet()).containsExactly(1)
            // Nivel con su rango (D-039): sin horas, E.
            assertThat(areas.map { it.levelLabel }.toSet()).containsExactly("NV 01 · E")
        }
    }

    @Test
    fun `sin ninguna frase no hay yo futuro y con frase sale el camino`() = runTest(dispatcher) {
        val id = onboard()
        val vm = viewModel()
        repos.log.setDone(id, dec(1), done = true)
        advanceUntilIdle()
        assertThat(vm.state.value.future).isNull()

        repos.profile.setFutureSelf(FutureSelf(Area.MIND, "Pienso con calma", goalHours = 100))
        advanceUntilIdle()
        // 30 min de 100 h: el % se redondea hacia abajo y el relleno es exacto.
        assertThat(vm.state.value.future).isEqualTo(FutureUi("0 %", 0.005f))
    }

    @Test
    fun `una fila desplegada muestra la frase, el camino, las horas por habito y los ultimos 30 dias`() = runTest(dispatcher) {
        val id = onboard()
        repos.profile.setFutureSelf(FutureSelf(Area.MIND, "Pienso con calma", goalHours = 500))
        val vm = viewModel()
        repos.log.setDone(id, dec(1), done = true)
        vm.toggleArea(Area.MIND)
        advanceUntilIdle()

        val mind = vm.state.value.areas.first { it.area == Area.MIND }
        assertThat(mind.expanded).isTrue()
        assertThat(mind.phrase).isEqualTo("Pienso con calma")
        assertThat(mind.towardFuture).isEqualTo("Hacia tu yo futuro: 0,5 de 500 h (0 %)")
        assertThat(mind.habits).containsExactly("Definir 3 prioridades · 0,5 h")
        assertThat(mind.recent).isEqualTo("Últimos 30 días: 0,5 h")
        val body = vm.state.value.areas.first { it.area == Area.BODY }
        assertThat(body.expanded).isFalse()
        assertThat(body.phrase).isNull()
        assertThat(body.towardFuture).isNull()

        vm.toggleArea(Area.MIND)
        assertThat(vm.state.value.areas.first { it.area == Area.MIND }.expanded).isFalse()
    }

    @Test
    fun `las horas invertidas se redondean hacia abajo como en la celebracion`() = runTest(dispatcher) {
        val id = onboard()
        repos.profile.setFutureSelf(FutureSelf(Area.MIND, "Pienso con calma", goalHours = 500))
        repos.habit.create(HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 35, EVERY_DAY))
        val read = repos.habit.observeHabits().first().first { it.habit.title == "Leer" }.habit.id
        val vm = viewModel()
        repos.log.setDone(id, dec(1), done = true)
        repos.log.setDone(read, dec(1), done = true)
        vm.toggleArea(Area.MIND)
        advanceUntilIdle()

        // 65 min: 1 h hecha (no «1,1 h»); 35 min: 0,5 h (no «0,6 h»). Lo que falta, hacia arriba.
        assertThat(vm.state.value.hoursTitle).isEqualTo("TUS HORAS · 1 h en total")
        val mind = vm.state.value.areas.first { it.area == Area.MIND }
        assertThat(mind.progressText).isEqualTo("1 h · te faltan 4 h para el 2")
        assertThat(mind.towardFuture).isEqualTo("Hacia tu yo futuro: 1 de 500 h (0 %)")
        assertThat(mind.habits).containsExactly("Definir 3 prioridades · 0,5 h", "Leer · 0,5 h")
        assertThat(mind.recent).isEqualTo("Últimos 30 días: 1 h")
    }

    @Test
    fun `HITOS lista solo los celebrados, del mas reciente al mas antiguo, con su fecha`() = runTest(dispatcher) {
        onboard()
        db.milestoneDao.upsert(
            listOf(
                Milestone(MilestoneType.STREAK, 7, null, dec(7), celebrated = true),
                Milestone(MilestoneType.AREA_LEVEL, 2, Area.BODY, dec(3), celebrated = true),
                Milestone(MilestoneType.GLOBAL_LEVEL, 2, null, dec(8), celebrated = false),
            ).map(MilestoneEntity::of),
        )
        val vm = viewModel()
        advanceUntilIdle()
        assertThat(vm.state.value.milestones).containsExactly("7 DÍAS · 7 dic 2026", "CUERPO · NIVEL 2 · 3 dic 2026").inOrder()
        assertThat(vm.state.value.milestonesOpen).isFalse()

        vm.toggleMilestones()
        assertThat(vm.state.value.milestonesOpen).isTrue()
    }
}
