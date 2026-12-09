package com.isiteki.app.feature.plan

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.navigation.Routes
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeSettings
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
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.After
import org.junit.Before
import org.junit.Test

// Plan del día (D-028). Hoy = miércoles 2026-12-09.
@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()
    private val madrid = TimeZone.of("Europe/Madrid")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** «Entrenar» (diario, 30 min) y «Llamar» (2 veces por semana). Devuelve sus ids. */
    private suspend fun seed(): Pair<String, String> {
        repos.profile.completeOnboarding(onboardingInput())
        repos.habit.create(HabitDraft("Llamar", Area.FAMILY, HabitType.ASPIRATIONAL, 15, Cadence.TimesPerWeek(2)))
        val all = repos.habit.observeHabits().first().map { it.habit }
        return all.first { it.title == "Entrenar" }.id to all.first { it.title == "Llamar" }.id
    }

    private fun plan(date: LocalDate = dec(9)) = PlanViewModel(
        SavedStateHandle(mapOf(Routes.PLAN_DATE_ARG to date.toString())),
        dates,
        repos.journal,
        repos.plan,
        settings,
    ) { madrid }

    private fun TestScope.collect(flow: Flow<*>) {
        backgroundScope.launch(dispatcher) { flow.collect {} }
    }

    @Test
    fun `muestra los habitos del dia y los semanales aparte con su progreso`() = runTest(dispatcher) {
        val (train, call) = seed()
        val vm = plan()
        collect(vm.state)
        with(vm.state.value) {
            assertThat(loading).isFalse()
            assertThat(title).isEqualTo("Plan de hoy")
            assertThat(rows.map { it.id }).containsExactly(train)
            assertThat(weekly.map { it.id }).containsExactly(call)
            assertThat(weekly.single().weekly).isEqualTo("0/2")
            assertThat(rows.single().setting.time).isNull()
            assertThat(canSave).isTrue()
        }
        assertThat(plan(dec(10)).state.value.title).isEqualTo("Plan de mañana")
    }

    @Test
    fun `atras sin LISTO no guarda nada`() = runTest(dispatcher) {
        val (train, _) = seed()
        val vm = plan()
        collect(vm.state)
        vm.setTime(train, LocalTime(7, 0))
        vm.setMinutes(train, 45)
        assertThat(vm.state.value.rows.single().setting.minutes).isEqualTo(45)
        assertThat(db.plans.value).isEmpty()
        assertThat(settings.value.value.plannedDates).isEmpty()
    }

    @Test
    fun `dar hora a una fila no la mueve mientras el plan esta abierto`() = runTest(dispatcher) {
        val (train, _) = seed()
        repos.habit.create(HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(DayOfWeek.entries.toSet())))
        val read = repos.habit.observeHabits().first().map { it.habit }.first { it.title == "Leer" }.id
        val vm = plan()
        collect(vm.state)
        assertThat(vm.state.value.rows.map { it.id }).containsExactly(train, read).inOrder()
        // Con hora, «Leer» iría primero en la agenda; con la pantalla abierta se queda en su sitio.
        vm.setTime(read, LocalTime(6, 0))
        assertThat(vm.state.value.rows.map { it.id }).containsExactly(train, read).inOrder()
        assertThat(vm.state.value.rows.last().setting.time).isEqualTo(LocalTime(6, 0))
    }

    @Test
    fun `LISTO guarda lo cambiado, marca el dia y cuenta los avisos`() = runTest(dispatcher) {
        val (train, call) = seed()
        val vm = plan()
        collect(vm.state)
        vm.setTime(train, LocalTime(7, 0))
        vm.setMinutes(train, 45)
        vm.toggleSkip(call)
        vm.done()
        assertThat(repos.plan.observePlans().first()).containsExactly(
            DayPlan(train, dec(9), startTime = LocalTime(7, 0), minutes = 45),
            DayPlan(call, dec(9), skipped = true),
        )
        assertThat(settings.value.value.plannedDates).containsExactly(dec(9))
        assertThat(vm.state.value.finished).isEqualTo("Día planificado. 1 aviso.")
        assertThat(vm.state.value.canSave).isFalse()
    }

    @Test
    fun `sin avisos el texto no cuenta nada y no se escriben planes sin cambios`() = runTest(dispatcher) {
        seed()
        val vm = plan()
        collect(vm.state)
        vm.done()
        assertThat(db.plans.value).isEmpty()
        assertThat(settings.value.value.plannedDates).containsExactly(dec(9))
        assertThat(vm.state.value.finished).isEqualTo("Día planificado.")
    }

    @Test
    fun `con los avisos de habitos apagados no promete avisos`() = runTest(dispatcher) {
        val (train, _) = seed()
        settings.value.value = LocalSettings(habitAlarmsEnabled = false)
        val vm = plan()
        collect(vm.state)
        vm.setTime(train, LocalTime(7, 0))
        vm.done()
        assertThat(vm.state.value.finished).isEqualTo("Día planificado.")
    }

    @Test
    fun `un doble toque en LISTO guarda una vez`() = runTest(dispatcher) {
        val (train, _) = seed()
        val vm = plan()
        collect(vm.state)
        vm.setMinutes(train, 20)
        vm.done()
        vm.done()
        assertThat(db.plans.value).hasSize(1)
        assertThat(vm.state.value.finished).isEqualTo("Día planificado.")
    }

    @Test
    fun `plural de los avisos`() {
        assertThat(plannedNotice(0)).isEqualTo("Día planificado.")
        assertThat(plannedNotice(1)).isEqualTo("Día planificado. 1 aviso.")
        assertThat(plannedNotice(3)).isEqualTo("Día planificado. 3 avisos.")
    }

    @Test
    fun `el plan de ayer ya no se puede guardar`() = runTest(dispatcher) {
        seed()
        val vm = plan()
        collect(vm.state)
        dates.set(dec(10))
        assertThat(vm.state.value.expired).isTrue()
        vm.done()
        assertThat(settings.value.value.plannedDates).isEmpty()
        assertThat(vm.state.value.finished).isNull()
    }

    @Test
    fun `un habito ya registrado sale hecho y no cuenta como aviso`() = runTest(dispatcher) {
        val (train, _) = seed()
        repos.plan.save(DayPlan(train, dec(9), startTime = LocalTime(7, 0)))
        repos.log.setDone(train, dec(9), true)
        val vm = plan()
        collect(vm.state)
        assertThat(vm.state.value.rows.single().done).isTrue()
        vm.done()
        assertThat(vm.state.value.finished).isEqualTo("Día planificado.")
    }

    @Test
    fun `quitar un habito que se registro con el plan abierto se rechaza y lo devuelve`() = runTest(dispatcher) {
        // Codex F2: «quitar» en el borrador, HECHO desde un aviso y después LISTO.
        val (train, _) = seed()
        val vm = plan()
        collect(vm.state)
        vm.toggleSkip(train)
        repos.log.setDone(train, dec(9), true)
        vm.done()
        assertThat(vm.state.value.error).isEqualTo("Ya está hecho: no se quita. Vuelve a tocar LISTO.")
        assertThat(db.plans.value).isEmpty()
        assertThat(vm.state.value.rows.single().setting.skipped).isFalse()
        vm.done()
        assertThat(vm.state.value.finished).isEqualTo("Día planificado.")
        assertThat(repos.plan.observePlans().first()).isEmpty()
    }

    @Test
    fun `LISTO no cuenta los avisos que ya pasaron hoy`() = runTest(dispatcher) {
        // Codex F11: a las 18:00 se confirma el plan con un único hábito a las 07:00.
        val (train, _) = seed()
        dates.millis = LocalDateTime(dec(9), LocalTime(18, 0)).toInstant(madrid).toEpochMilliseconds()
        val vm = plan()
        collect(vm.state)
        vm.setTime(train, LocalTime(7, 0))
        vm.done()
        assertThat(vm.state.value.finished).isEqualTo("Día planificado.")
    }
}
