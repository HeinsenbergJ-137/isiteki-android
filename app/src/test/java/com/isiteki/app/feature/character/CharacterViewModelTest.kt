package com.isiteki.app.feature.character

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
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
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Test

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
        repos.profile.completeOnboarding(
            OnboardingInput(
                "Neo",
                LocalTime(7, 30),
                CustomHabitInput("Definir 3 prioridades", Area.MIND, HabitType.NON_NEGOTIABLE),
                emptySet(),
            ),
        )
        return repos.habit.observeHabits().first().single().habit.id
    }

    @Test
    fun `personaje refleja nivel global y atributos reales`() = runTest(dispatcher) {
        val id = onboard()
        val vm = CharacterViewModel(repos.journal)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        repos.log.setDone(id, dec(1), done = true)
        advanceUntilIdle()

        val s = vm.state.value
        assertThat(s.name).isEqualTo("Neo")
        assertThat(s.level).isEqualTo(1)
        assertThat(s.totalHours).isEqualTo("0,5 h")
        assertThat(s.attributes.map { it.area }).containsExactlyElementsIn(Area.entries).inOrder()
        assertThat(s.attributes.first { it.area == Area.MIND }.progressText).isEqualTo("Mente 0,5 h · nivel 1 · te faltan 4,5 h para el 2")
        assertThat(s.attributes.first { it.area == Area.BODY }.progressText).isEqualTo("Cuerpo 0 h · nivel 1 · te faltan 5 h para el 2")
    }

    @Test
    fun `sin perfil ni registros el personaje empieza en nivel 1`() = runTest(dispatcher) {
        val vm = CharacterViewModel(repos.journal)
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        advanceUntilIdle()
        with(vm.state.value) {
            assertThat(loading).isFalse()
            assertThat(name).isEmpty()
            assertThat(level).isEqualTo(1)
            assertThat(totalHours).isEqualTo("0 h")
            assertThat(streak).isEqualTo(0)
            assertThat(attributes.map { it.level }.toSet()).containsExactly(1)
        }
    }
}
