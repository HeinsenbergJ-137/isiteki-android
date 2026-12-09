package com.isiteki.app.feature.focus

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeFocusRepository
import com.isiteki.app.testing.FocusKit
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test

// Pantalla de enfoque (D-032): cuenta atrás, pausa, fin, TERMINAR y HECHO por la ruta de siempre.
@OptIn(ExperimentalCoroutinesApi::class)
class FocusViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val focus = FakeFocusRepository()
    private val kit = FocusKit(focus, repos, dates)
    private val min = 60_000L
    private val t0 = 1_800_000_000_000L

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** «Entrenar» (30 min) con una sesión de enfoque que empieza en [t0]. Devuelve su id. */
    private suspend fun seed(planned: Int = 30): String {
        repos.profile.completeOnboarding(onboardingInput())
        val id = repos.habit.observeHabits().first().single().habit.id
        focus.session.value = FocusSession(id, dec(9), planned, t0, id = "s1")
        return id
    }

    private fun at(millis: Long) {
        // El reloj falso suma 1 ms en cada lectura: se deja justo antes.
        dates.millis = millis - 1
    }

    private fun TestScope.newViewModel(): FocusViewModel {
        val vm = FocusViewModel(focus, repos.journal, kit.sync, dates) { TimeZone.UTC }
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        return vm
    }

    @Test
    fun `muestra el habito, la cuenta atras y la hora de fin`() = runTest(dispatcher) {
        seed()
        at(t0 + 5 * min + 47_000)
        val vm = newViewModel()
        with(vm.state.value) {
            assertThat(title).isEqualTo("Entrenar")
            assertThat(countdown).isEqualTo("24:13")
            // 1_800_000_000_000 ms = 2027-01-15T08:00:00Z; +30 min.
            assertThat(endsAt).isEqualTo("termina a las 08:30")
            assertThat(finished).isFalse()
            assertThat(progress).isWithin(0.001f).of(347f / 1800f)
        }
    }

    @Test
    fun `la cuenta atras baja cada segundo`() = runTest(dispatcher) {
        seed()
        at(t0)
        val vm = newViewModel()
        assertThat(vm.state.value.countdown).isEqualTo("30:00")
        at(t0 + 10_000)
        advanceTimeBy(1_001)
        assertThat(vm.state.value.countdown).isEqualTo("29:50")
    }

    @Test
    fun `pausar para la cuenta y seguir la retoma`() = runTest(dispatcher) {
        seed()
        at(t0 + 10 * min)
        val vm = newViewModel()
        vm.togglePause()
        assertThat(focus.session.value!!.isPaused).isTrue()
        with(vm.state.value) {
            assertThat(paused).isTrue()
            assertThat(endsAt).isEqualTo("en pausa")
        }
        at(t0 + 15 * min)
        vm.togglePause()
        // El reloj falso suma 1 ms por lectura: 5 min, al milisegundo.
        assertThat(focus.session.value!!.pausedTotalMillis).isIn(com.google.common.collect.Range.closed(5 * min - 5, 5 * min))
        assertThat(focus.session.value!!.revision).isEqualTo(2)
        assertThat(kit.poster.ongoing?.title).isEqualTo("Entrenar")
        assertThat(kit.alarm.scheduled).isNotNull()
    }

    @Test
    fun `al cumplirse muestra Tiempo cumplido y avisa una sola vez`() = runTest(dispatcher) {
        seed()
        at(t0 + 31 * min)
        val vm = newViewModel()
        assertThat(vm.state.value.finished).isTrue()
        assertThat(vm.state.value.countdown).isEqualTo("00:00")
        vm.dismissFinish()
        assertThat(kit.poster.calls.count { it == "showEnd" }).isEqualTo(1)
        assertThat(kit.poster.end).isEqualTo("Entrenar" to false)

        // Dos toques de `+5 MIN` sobre el mismo fin suman 5.
        vm.extend()
        vm.extend()
        assertThat(focus.session.value!!.plannedMinutes).isEqualTo(35)
        assertThat(vm.state.value.finished).isFalse()
        assertThat(vm.state.value.countdown).isEqualTo("05:00")
    }

    @Test
    fun `TERMINAR pregunta lo que llevas y NO cierra sin registrar`() = runTest(dispatcher) {
        seed()
        at(t0 + 18 * min + 30_000)
        val vm = newViewModel()
        vm.askFinish()
        assertThat(vm.state.value.confirm).isEqualTo("Llevas 18 min. ¿Lo marcas como hecho?")

        vm.notDone()
        assertThat(focus.session.value).isNull()
        assertThat(db.activeLogs()).isEmpty()
        assertThat(vm.state.value.exit).isEqualTo(FocusExit.Closed())
        assertThat(vm.state.value.gone).isFalse()
        assertThat(kit.poster.calls).contains("cancelOngoing")
        assertThat(kit.alarm.scheduled).isNull()
    }

    @Test
    fun `HECHO registra los minutos del dia, no los del temporizador`() = runTest(dispatcher) {
        val id = seed(planned = 1)
        // Hoy vale 40 min (plan del día): eso se congela, aunque el temporizador durara 1.
        repos.plan.save(DayPlan(id, dec(9), minutes = 40))
        at(t0 + 2 * min)
        val vm = newViewModel()
        vm.done()
        vm.done()
        assertThat(db.activeLogs().single().minutes).isEqualTo(40)
        assertThat(focus.session.value).isNull()
        assertThat(vm.state.value.exit).isEqualTo(FocusExit.Logged(id, dec(9)))
    }

    @Test
    fun `cruzada la medianoche registra en el dia de la sesion`() = runTest(dispatcher) {
        val id = seed()
        dates.set(dec(10))
        val vm = newViewModel()
        vm.done()
        assertThat(db.activeLogs().single().localDate).isEqualTo(dec(9))
        assertThat(vm.state.value.exit).isEqualTo(FocusExit.Logged(id, dec(9)))
    }

    @Test
    fun `con el dia ya cerrado no registra y cierra la sesion`() = runTest(dispatcher) {
        seed()
        dates.set(dec(11))
        val vm = newViewModel()
        vm.done()
        assertThat(db.activeLogs()).isEmpty()
        assertThat(focus.session.value).isNull()
        assertThat(vm.state.value.exit).isEqualTo(FocusExit.Closed("Ese día ya está cerrado."))
    }

    @Test
    fun `ya registrado desde otra pantalla no suma dos veces`() = runTest(dispatcher) {
        val id = seed()
        repos.log.setDone(id, dec(9), true)
        val vm = newViewModel()
        vm.done()
        assertThat(db.activeLogs()).hasSize(1)
        assertThat(vm.state.value.exit).isEqualTo(FocusExit.Closed("Ya estaba hecho."))
    }

    @Test
    fun `sin sesion la pantalla se cierra sola`() = runTest(dispatcher) {
        repos.profile.completeOnboarding(onboardingInput())
        val vm = newViewModel()
        assertThat(vm.state.value.gone).isTrue()
    }
}
