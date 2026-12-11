package com.isiteki.app.feature.today

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.CelebrationSound
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.testing.EVERY_DAY
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeFocusRepository
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.FakeSoundPlayer
import com.isiteki.app.testing.FocusKit
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

// Enfoque desde Hoy (D-032): botón de «Solo hoy», franja de la sesión y celebración de HECHO.
@OptIn(ExperimentalCoroutinesApi::class)
class TodayFocusViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val sounds = FakeSoundPlayer()
    private val focus = FakeFocusRepository()
    private val kit = FocusKit(focus, repos, dates)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** «Entrenar» (30 min) y «Leer» (20 min), los dos diarios. Devuelve sus ids. */
    private suspend fun seed(): Pair<String, String> {
        repos.profile.completeOnboarding(onboardingInput())
        repos.habit.create(HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(EVERY_DAY)))
        val all = repos.habit.observeHabits().first().map { it.habit }
        return all.first { it.title == "Entrenar" }.id to all.first { it.title == "Leer" }.id
    }

    private fun TestScope.newViewModel(): TodayViewModel {
        val vm = TodayViewModel(
            repos.journal,
            repos.log,
            repos.habit,
            repos.plan,
            FakeSettings(),
            sounds,
            dates,
            focus,
            kit.start,
            repos.monthPlan,
        )
        backgroundScope.launch(dispatcher) { vm.state.collect {} }
        return vm
    }

    @Test
    fun `Solo hoy ofrece empezar el enfoque con los minutos del dia`() = runTest(dispatcher) {
        val (train, _) = seed()
        val vm = newViewModel()
        vm.openSolo(train)
        assertThat(vm.state.value.solo!!.focus!!.label).isEqualTo("EMPEZAR ENFOQUE · 30 min")
        focus.oneMinute.value = true
        assertThat(vm.state.value.solo!!.focus!!.label).isEqualTo("EMPEZAR ENFOQUE · 1 min")
    }

    @Test
    fun `empezar crea la sesion, abre el enfoque y la franja aparece y desaparece`() = runTest(dispatcher) {
        val (train, _) = seed()
        val vm = newViewModel()
        assertThat(vm.state.value.focusStrip).isNull()
        dates.millis = 1_000_000L
        vm.openSolo(train)
        vm.startFocus()

        val session = focus.session.value!!
        assertThat(session.habitId).isEqualTo(train)
        assertThat(session.date).isEqualTo(dec(9))
        assertThat(session.plannedMinutes).isEqualTo(30)
        assertThat(kit.poster.ongoing?.title).isEqualTo("Entrenar")
        with(vm.state.value) {
            assertThat(openFocus).isTrue()
            assertThat(solo).isNull()
            assertThat(focusStrip).isEqualTo(FocusStripUi("▶ ENTRENAR", "30:00"))
        }
        vm.onFocusOpened()
        assertThat(vm.state.value.openFocus).isFalse()

        focus.session.value = session.pause(session.startedAtMillis + 60_000)
        assertThat(vm.state.value.focusStrip).isEqualTo(FocusStripUi("‖ ENTRENAR", "29:00"))

        focus.end(session.id)
        assertThat(vm.state.value.focusStrip).isNull()
    }

    @Test
    fun `con otra sesion en curso pide terminarla antes y no empieza otra`() = runTest(dispatcher) {
        val (train, read) = seed()
        focus.session.value = FocusSession(train, dec(9), 30, dates.millis)
        val vm = newViewModel()
        vm.openSolo(read)
        assertThat(vm.state.value.solo!!.focus!!.label).isEqualTo("TERMINA ANTES EL ENFOQUE DE ENTRENAR")
        vm.startFocus()
        assertThat(focus.session.value!!.habitId).isEqualTo(train)
        assertThat(vm.state.value.openFocus).isTrue()
        assertThat(kit.poster.calls).isEmpty()

        vm.openSolo(train)
        assertThat(vm.state.value.solo!!.focus!!.label).isEqualTo("VOLVER AL ENFOQUE")
    }

    @Test
    fun `un habito ya hecho no ofrece enfoque`() = runTest(dispatcher) {
        val (train, _) = seed()
        repos.log.setDone(train, dec(9), true)
        val vm = newViewModel()
        vm.openSolo(train)
        assertThat(vm.state.value.solo!!.focus).isNull()
        vm.startFocus()
        assertThat(focus.session.value).isNull()
        assertThat(vm.state.value.notice).isEqualTo("Ya está hecho.")
    }

    @Test
    fun `HECHO en el enfoque se celebra en Hoy como un toque`() = runTest(dispatcher) {
        val (train, _) = seed()
        val vm = newViewModel()
        repos.log.markDone(train, dec(9))
        vm.onFocusLogged(train, dec(9))
        with(vm.state.value) {
            assertThat(micro!!.habitId).isEqualTo(train)
            assertThat(micro.late).isFalse()
            assertThat(dayCounts).isTrue()
        }
        assertThat(sounds.played).containsExactly(CelebrationSound.DAY_COUNTS)
    }
}
