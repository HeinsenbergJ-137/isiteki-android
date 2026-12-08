package com.isiteki.app.feature.onboarding

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(6)) // domingo
    private val repos = db.repositories(dates)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `onboarding solo se puede iniciar con nombre y habito`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(repos.profile)
        assertThat(vm.state.value.canStart).isFalse()
        vm.setName("Neo")
        assertThat(vm.state.value.canStart).isFalse()
        vm.setHabitTitle("Leer 10 páginas")
        vm.toggleTemplate("time_3_priorities")
        assertThat(vm.state.value.canStart).isTrue()
        vm.shiftReviewTime(-1)
        assertThat(vm.state.value.reviewTimeLabel).isEqualTo("07:00")

        vm.start()
        advanceUntilIdle()
        assertThat(vm.state.value.finished).isTrue()
        assertThat(repos.habit.observeHabits().first()).hasSize(2)
    }

    @Test
    fun `onboarding bloquea plantillas al llegar a 5 habitos`() = runTest(dispatcher) {
        val vm = OnboardingViewModel(repos.profile)
        vm.state.value.templates.take(4).forEach { vm.toggleTemplate(it.key) }
        val rest = vm.state.value.templates.drop(4)
        assertThat(rest.none { it.enabled }).isTrue()
    }
}
