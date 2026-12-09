package com.isiteki.app.feature.today

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.rules.CustomHabitInput
import com.isiteki.app.domain.rules.DayStatus
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModelTest {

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

    private fun today() = TodayViewModel(dates, repos.journal, repos.log)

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
    fun `un habito hecho muestra la xp congelada de su registro y uno pendiente la de su tipo`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.habits.single().xp).isEqualTo(20) // pendiente: xpFor(NON_NEGOTIABLE)

        vm.toggle(id)
        advanceUntilIdle()
        // Registro de cuando los valores de XP eran otros: se muestra lo congelado, no xpFor.
        val log = db.activeLogs().single()
        db.logs.value += log.id to log.copy(xpAwarded = 12)
        advanceUntilIdle()
        with(vm.state.value) {
            assertThat(habits.single().xp).isEqualTo(12)
            assertThat(xpToday).isEqualTo(12)
        }
    }

    @Test
    fun `un fallo inesperado al marcar avisa y deja volver a tocar`() = runTest(dispatcher) {
        val id = onboard()
        var failNext = true
        val flaky = object : HabitLogRepository by repos.log {
            override suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult {
                if (failNext) {
                    failNext = false
                    error("Fallo simulado de disco")
                }
                return repos.log.setDone(habitId, date, done)
            }
        }
        val vm = TodayViewModel(dates, repos.journal, flaky)
        collect(vm.state)

        vm.toggle(id)
        advanceUntilIdle()
        assertThat(db.logs.value).isEmpty()
        assertThat(vm.state.value.habits.single().done).isFalse()
        assertThat(vm.state.value.notice).contains("NO SE PUDO GUARDAR")

        vm.toggle(id) // reintento: el toque fallido no quedó bloqueado como «en curso»
        advanceUntilIdle()
        assertThat(vm.state.value.habits.single().done).isTrue()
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
    fun `sin perfil ni habitos hoy sale vacio y un toque no escribe nada`() = runTest(dispatcher) {
        val vm = today()
        collect(vm.state)
        with(vm.state.value) {
            assertThat(loading).isFalse()
            assertThat(habits).isEmpty()
            assertThat(level).isEqualTo(1)
            assertThat(xpToday).isEqualTo(0)
            assertThat(streak).isEqualTo(0)
            assertThat(reviewAvailable).isFalse()
            assertThat(todayStatus).isEqualTo(DayStatus.NEUTRAL)
        }
        vm.toggle("desconocido")
        advanceUntilIdle()
        assertThat(db.logs.value).isEmpty()
        assertThat(vm.state.value.notice).isNull()
    }

    @Test
    fun `toques rapidos con emisiones retrasadas no duplican ni pierden registros`() {
        // Despachador estándar: nada se ejecuta hasta que el test lo deja; la lista llega 100 ms tarde.
        val standard = StandardTestDispatcher()
        Dispatchers.setMain(standard)
        runTest(standard) {
            val id = onboard()
            val slowJournal = object : JournalRepository {
                override fun observe() = repos.journal.observe().onEach { delay(100) }
            }
            val vm = TodayViewModel(dates, slowJournal, repos.log)
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
            assertThat(vm.state.value.habits.single().done).isFalse()

            // Dos toques antes de que corra nada: el segundo se ignora porque el primero está en curso.
            vm.toggle(id)
            vm.toggle(id)
            runCurrent()
            assertThat(db.activeLogs()).hasSize(1)
            assertThat(vm.state.value.habits.single().done).isFalse() // la lista aún no se ha enterado

            // Tercer toque sobre la lista vieja: repite lo que el usuario ve (marcar), sin duplicar fila ni XP.
            vm.toggle(id)
            advanceUntilIdle()
            assertThat(db.logs.value).hasSize(1)
            with(vm.state.value) {
                assertThat(habits.single().done).isTrue()
                assertThat(xpToday).isEqualTo(20)
                assertThat(notice).isNull()
            }

            // Con la lista al día, el siguiente toque desmarca.
            vm.toggle(id)
            advanceUntilIdle()
            assertThat(db.activeLogs()).isEmpty()
            assertThat(vm.state.value.habits.single().done).isFalse()
            assertThat(vm.state.value.xpToday).isEqualTo(0)
        }
    }

    @Test
    fun `el aviso se consume al mostrarse`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        dates.advanceClockOnly(dec(7))
        vm.toggle(id)
        assertThat(vm.state.value.notice).isNotNull()
        vm.onNoticeShown()
        assertThat(vm.state.value.notice).isNull()
    }

    @Test
    fun `un toque de las 23 59 59 que se escribe pasada la medianoche se rechaza y se recupera en la revision`() =
        runTest(dispatcher) {
            val id = onboard()
            // La medianoche llega entre el toque (comprobado el domingo 6) y la escritura.
            val lateWriter = object : HabitLogRepository by repos.log {
                override suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult {
                    dates.advanceClockOnly(dec(7))
                    return repos.log.setDone(habitId, date, done)
                }
            }
            val vm = TodayViewModel(dates, repos.journal, lateWriter)
            collect(vm.state)

            vm.toggle(id)
            advanceUntilIdle()
            assertThat(db.logs.value).isEmpty()
            assertThat(vm.state.value.notice).isEqualTo("// SOLO SE EDITA HOY. AYER SE CORRIGE EN LA REVISIÓN.")
            assertThat(vm.state.value.date).isEqualTo(dec(7))
            assertThat(vm.state.value.reviewAvailable).isTrue()

            // La revisión matutina del domingo lo recupera.
            assertThat(repos.review.confirm(ReviewDraft(dec(6), emptySet(), setOf(id), null, null))).isEqualTo(ReviewResult.Ok)
            advanceUntilIdle()
            assertThat(db.activeLogs().single().localDate).isEqualTo(dec(6))
            assertThat(vm.state.value.yesterdayStatus).isEqualTo(DayStatus.DONE)
        }
}
