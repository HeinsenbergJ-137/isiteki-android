package com.isiteki.app.feature.review

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.navigation.Routes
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
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MorningReviewViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(6)) // domingo
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun onboard(): String {
        repos.profile.completeOnboarding(
            onboardingInput(),
        )
        return repos.habit.observeHabits().first().single().habit.id
    }

    private fun review(handle: SavedStateHandle = SavedStateHandle()) =
        MorningReviewViewModel(handle, dates, repos.profile, repos.habit, repos.log, repos.review, settings, repos.dayNote)

    /** Mantiene suscrito el StateFlow (WhileSubscribed) durante el test. */
    private fun TestScope.collect(flow: kotlinx.coroutines.flow.Flow<*>) {
        backgroundScope.launch(dispatcher) { flow.collect {} }
    }

    @Test
    fun `lo mejor del dia escrito en Mes la noche anterior ya sale escrito en la revision`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(6))
        repos.dayNote.setBestOfDay(dec(6), "Terminé la API")
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()

        assertThat(vm.state.value.moment).isEqualTo("Terminé la API")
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
        vm.setMood(3)
        vm.confirm()
        advanceUntilIdle()

        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.CONFIRMED)
        assertThat(db.activeLogs()).isEmpty()
        val saved = repos.review.observeReviews().first().single()
        assertThat(saved.sleepHours).isEqualTo(7.5f)
        assertThat(saved.mood).isEqualTo(3)
        assertThat(repos.dayNote.observeNotes().first().single().bestOfDay).isEqualTo("Cena con amigos")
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
        vm.setMood(3)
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
    fun `el momento no parte un emoji en el limite y se guarda sin espacio final`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()

        val emoji = "😀" // 2 unidades UTF-16, 1 grafema
        vm.setMoment("x".repeat(79) + emoji + "zzz")
        assertThat(vm.state.value.moment).isEqualTo("x".repeat(79) + emoji)
        vm.setMoment("Cena con ") // escribir un espacio al final sigue siendo posible
        assertThat(vm.state.value.moment).isEqualTo("Cena con ")
        vm.setMood(3)
        vm.confirm()
        advanceUntilIdle()
        assertThat(repos.dayNote.observeNotes().first().single().bestOfDay).isEqualTo("Cena con")
    }

    @Test
    fun `confirmar con hoy sin planificar pasa al plan de hoy`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        assertThat(vm.state.value.planNext).isNull()
        vm.setMood(3)
        vm.confirm()
        advanceUntilIdle()
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.CONFIRMED)
        assertThat(vm.state.value.planNext).isEqualTo(dec(7))
    }

    @Test
    fun `confirmar con hoy ya planificado vuelve a Hoy`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(7))
        settings.markDayPlanned(dec(7), dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        vm.setMood(3)
        vm.confirm()
        advanceUntilIdle()
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.CONFIRMED)
        assertThat(vm.state.value.planNext).isNull()
    }

    @Test
    fun `sin animo no se confirma`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.EDITING)
        assertThat(vm.state.value.mood).isNull()
        assertThat(vm.state.value.canConfirm).isFalse()

        vm.confirm()
        advanceUntilIdle()
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.EDITING)
        assertThat(db.reviews.value).isEmpty()

        // Un ánimo fuera de 1 a 5 no se acepta; uno válido sí, y otro lo cambia.
        vm.setMood(0)
        assertThat(vm.state.value.canConfirm).isFalse()
        vm.setMood(2)
        vm.setMood(1)
        assertThat(vm.state.value.mood).isEqualTo(1)
        assertThat(vm.state.value.canConfirm).isTrue()
        vm.confirm()
        advanceUntilIdle()
        assertThat(vm.state.value.phase).isEqualTo(ReviewPhase.CONFIRMED)
        assertThat(repos.review.observeReviews().first().single().mood).isEqualTo(1)
    }

    // ---- Línea tras la revisión (D-036) ----

    @Test
    fun `si ayer conto la linea lo dice con sus minutos`() = runTest(dispatcher) {
        val id = onboard()
        repos.log.setDone(id, dec(6), done = true)
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        assertThat(vm.state.value.afterLine).isNull()

        vm.setMood(4)
        vm.confirm()
        advanceUntilIdle()
        assertThat(vm.state.value.afterLine).isEqualTo("Ayer contó. +30 min.")
    }

    @Test
    fun `el lunes tras una semana gris el modo duro lo dice`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(7))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        vm.setMood(3)
        vm.confirm()
        advanceUntilIdle()
        // El lunes 7, la semana del domingo 6 (sin registros) no contó; sin nacimiento, `Empieza otra.`
        assertThat(vm.state.value.afterLine).isEqualTo("Semana gris. Empieza otra.")
    }

    @Test
    fun `con dos animos bajos seguidos la linea es serena`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(7))
        assertThat(repos.review.confirm(ReviewDraft(dec(6), emptySet(), emptySet(), null, "", mood = 1))).isEqualTo(ReviewResult.Ok)
        dates.set(dec(8))
        val vm = review()
        collect(vm.state)
        advanceUntilIdle()
        vm.setMood(2)
        vm.confirm()
        advanceUntilIdle()
        assertThat(vm.state.value.afterLine).isEqualTo("Ayer fue ayer. Hoy, uno pequeño.")
    }
}
