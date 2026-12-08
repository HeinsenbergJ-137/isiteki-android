package com.isiteki.app.ui

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.FakeDatabase
import com.isiteki.app.data.FakeDateProvider
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.CustomHabitInput
import com.isiteki.app.domain.rules.DayStatus
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.dec
import com.isiteki.app.feature.onboarding.OnboardingViewModel
import com.isiteki.app.feature.review.MorningReviewViewModel
import com.isiteki.app.feature.review.ReviewPhase
import com.isiteki.app.feature.today.TodayViewModel
import com.isiteki.app.navigation.Routes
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
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(6)) // domingo
    private val repos = db.repositories(dates)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun onboard(): String {
        repos.profile.completeOnboarding(
            OnboardingInput("Neo", LocalTime(7, 30), CustomHabitInput("Entrenar", Area.HEALTH, HabitType.NON_NEGOTIABLE), emptySet()),
        )
        return repos.habit.observeHabits().first().single().habit.id
    }

    private fun today() = TodayViewModel(dates, repos.profile, repos.habit, repos.log, repos.review)
    private fun review(handle: SavedStateHandle = SavedStateHandle()) =
        MorningReviewViewModel(handle, dates, repos.profile, repos.habit, repos.log, repos.review)

    /** Mantiene suscrito el StateFlow (WhileSubscribed) durante el test. */
    private fun TestScope.collect(flow: kotlinx.coroutines.flow.Flow<*>) {
        backgroundScope.launch(dispatcher) { flow.collect {} }
    }

    @Test
    fun `hoy marca en 1 toque y actualiza xp, nivel y racha en vivo`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)

        assertThat(vm.state.value.habits.single().done).isFalse()
        assertThat(vm.state.value.todayStatus).isEqualTo(DayStatus.PENDING)

        vm.toggle(id)
        advanceUntilIdle()
        with(vm.state.value) {
            assertThat(habits.single().done).isTrue()
            assertThat(xpToday).isEqualTo(20)
            assertThat(xpIntoLevel).isEqualTo(20)
            assertThat(streak).isEqualTo(1)
            assertThat(todayStatus).isEqualTo(DayStatus.DONE)
        }

        vm.toggle(id) // desmarcar el último del día
        advanceUntilIdle()
        assertThat(vm.state.value.streak).isEqualTo(0)
        assertThat(vm.state.value.todayStatus).isEqualTo(DayStatus.PENDING)
    }

    @Test
    fun `hoy cambia de dia al cruzar la medianoche y ofrece la revision`() = runTest(dispatcher) {
        onboard()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.reviewAvailable).isFalse() // primer día: no hay ayer que revisar

        dates.set(dec(7))
        advanceUntilIdle()
        assertThat(vm.state.value.date).isEqualTo(dec(7))
        assertThat(vm.state.value.reviewAvailable).isTrue()
        assertThat(vm.state.value.yesterdayStatus).isEqualTo(DayStatus.PENDING)
    }

    @Test
    fun `la revision muestra los registros de ayer y confirma todo junto`() = runTest(dispatcher) {
        val id = onboard()
        repos.log.setDone(id, dec(6), done = true)
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()

        assertThat(vm.target).isEqualTo(dec(6))
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.EDITING)
        assertThat(vm.state.value.items.single().done).isTrue() // registro existente de ayer

        vm.toggle(id)
        vm.setSleep(7f)
        vm.adjustSleep(0.5f)
        vm.setMoment("Cena\ncon amigos")
        vm.confirm()
        advanceUntilIdle()

        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.CONFIRMED)
        assertThat(db.activeLogs()).isEmpty()
        val saved = repos.review.observeReviews().first().single()
        assertThat(saved.sleepHours).isEqualTo(7.5f)
        assertThat(saved.memorableMoment).isEqualTo("Cena con amigos")
    }

    @Test
    fun `revision abierta el lunes pasa a expirada el martes sin guardar`() = runTest(dispatcher) {
        val id = onboard()
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        vm.toggle(id)

        dates.set(dec(8)) // la pantalla sigue abierta
        advanceUntilIdle()
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.EXPIRED)
        assertThat(vm.state.value.canConfirm).isFalse()
        vm.confirm()
        advanceUntilIdle()
        assertThat(db.logs.value).isEmpty()
        assertThat(db.reviews.value).isEmpty()
    }

    @Test
    fun `toque a las 00 00 05 con la pantalla de ayer no escribe en ayer`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.date).isEqualTo(dec(6))

        dates.advanceClockOnly(dec(7)) // medianoche, antes del refresco de la pantalla
        vm.toggle(id)
        advanceUntilIdle()

        assertThat(db.logs.value).isEmpty() // ni ayer ni hoy: el toque se descarta
        assertThat(vm.state.value.date).isEqualTo(dec(7)) // la lista se actualizó
        assertThat(vm.state.value.notice).contains("NUEVO DÍA")
        vm.toggle(id) // segundo toque, ya sobre el día correcto
        advanceUntilIdle()
        assertThat(db.activeLogs().single().localDate).isEqualTo(dec(7))
    }

    @Test
    fun `la revision se abre para ayer segun el reloj actual`() = runTest(dispatcher) {
        onboard()
        val vm = today()
        collect(vm.state)
        dates.advanceClockOnly(dec(8))
        assertThat(vm.reviewTarget()).isEqualTo(dec(7))
    }

    @Test
    fun `restaurar el martes una revision abierta para el domingo la marca expirada`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(8)) // martes: el proceso se recrea con la ruta guardada
        val vm = review(SavedStateHandle(mapOf(Routes.REVIEW_DATE_ARG to dec(6).toString())))
        collect(vm.state)
        advanceUntilIdle()
        assertThat(vm.target).isEqualTo(dec(6))
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.EXPIRED)
    }

    @Test
    fun `doble toque en confirmar guarda una sola vez y termina en guardada`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        vm.confirm()
        vm.confirm()
        advanceUntilIdle()
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.CONFIRMED)
        assertThat(db.reviews.value).hasSize(1)
    }

    @Test
    fun `la revision muestra un registro de un habito archivado ese dia`() = runTest(dispatcher) {
        val id = onboard()
        repos.log.setDone(id, dec(6), done = true)
        repos.habit.archive(id)
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        assertThat(vm.state.value.items.single().done).isTrue()
    }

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
