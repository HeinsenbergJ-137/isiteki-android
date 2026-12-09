package com.isiteki.app.feature.today

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.rules.CelebrationSound
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitDraftError
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.FakeSoundPlayer
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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
    private val settings = FakeSettings()
    private val sounds = FakeSoundPlayer()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Perfil con 1 hábito diario de 30 min («Entrenar», Cuerpo). */
    private suspend fun onboard(birthDate: LocalDate? = null): String {
        repos.profile.completeOnboarding(
            onboardingInput(birthDate = birthDate),
        )
        return repos.habit.observeHabits().first().single().habit.id
    }

    /**
     * Perfil creado el lunes 30-11 con «Planificar el día» (diario) y «Llamar a mamá» (2 veces por
     * semana, semana entera: sin semana parcial). Deja el reloj en el domingo 6.
     */
    private suspend fun seedWithWeekly() {
        dates.set(LocalDate(2026, 11, 30))
        repos.profile.completeOnboarding(
            onboardingInput(habit = "Planificar el día", area = Area.MIND),
        )
        repos.habit.create(HabitDraft("Llamar a mamá", Area.FAMILY, HabitType.ASPIRATIONAL, 30, Cadence.TimesPerWeek(2)))
        dates.set(dec(6))
    }

    private fun today(
        journal: JournalRepository = repos.journal,
        logs: HabitLogRepository = repos.log,
        habits: HabitRepository = repos.habit,
    ) = TodayViewModel(journal, logs, habits, repos.plan, settings, sounds, dates)

    /** Mantiene suscrito el StateFlow (WhileSubscribed) durante el test. */
    private fun TestScope.collect(flow: Flow<*>) {
        backgroundScope.launch(dispatcher) { flow.collect {} }
    }

    /** Toque como lo hace la pantalla: fila y fecha de la lista que se ve. */
    private fun TodayViewModel.tapToday(id: String) {
        val s = state.value
        val row = (s.habits + s.weekly).first { it.id == id }
        toggle(id, s.date!!, !row.done)
    }

    private fun TodayViewModel.tapYesterday(id: String) {
        val s = state.value
        val row = (s.yesterdayHabits + s.yesterdayWeekly).first { it.id == id }
        toggle(id, s.yesterdayDate!!, !row.done, fromYesterdayTab = true)
    }

    @Test
    fun `marcar en 1 toque actualiza minutos, nivel y racha en vivo`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        with(vm.state.value) {
            assertThat(todayCount).isEqualTo("0/1")
            assertThat(nudge).isEqualTo("Un hábito basta para que hoy cuente.")
            assertThat(minutesToday).isEqualTo("HOY +0 min")
        }

        vm.tapToday(id)
        with(vm.state.value) {
            assertThat(habits.single().done).isTrue()
            assertThat(habits.single().subtitle).isEqualTo("Cuerpo · 30 min")
            assertThat(todayCount).isEqualTo("1/1")
            assertThat(nudge).isNull()
            assertThat(minutesToday).isEqualTo("HOY +30 min")
            assertThat(levelProgress).isGreaterThan(0f) // la barra del pie; el texto del nivel está en Personaje
            assertThat(streak).isEqualTo(1)
            assertThat(bestStreak).isEqualTo(1)
        }

        vm.tapToday(id)
        assertThat(vm.state.value.habits.single().done).isFalse()
        assertThat(vm.state.value.streak).isEqualTo(0)
    }

    @Test
    fun `sin fecha de nacimiento la cabecera muestra solo la fecha`() = runTest(dispatcher) {
        onboard()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.header).isEqualTo("DOM 06 DIC")
    }

    @Test
    fun `la cabecera es solo la fecha aunque haya nacimiento y modo duro`() = runTest(dispatcher) {
        // Hoy limpio (D-030): la semana de vida va a Personaje y el modo duro habla en los avisos.
        onboard(birthDate = LocalDate(2000, 1, 1))
        val vm = today()
        collect(vm.state)
        assertThat(LocalSettings().hardMode).isTrue()
        assertThat(vm.state.value.header).isEqualTo("DOM 06 DIC")
    }

    @Test
    fun `un habito hecho muestra los minutos congelados de su registro`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        vm.tapToday(id)
        // Después se sube el valor del hábito: el registro de hoy conserva sus 30 min.
        val current = draftOf(repos.habit.observeHabits().first().single(), dec(6))
        repos.habit.update(id, current.copy(minutes = 60))
        with(vm.state.value) {
            assertThat(habits.single().subtitle).isEqualTo("Cuerpo · 30 min")
            assertThat(minutesToday).isEqualTo("HOY +30 min")
        }
        vm.tapToday(id)
        assertThat(vm.state.value.habits.single().subtitle).isEqualTo("Cuerpo · 1 h")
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
        val vm = today(logs = flaky)
        collect(vm.state)

        vm.tapToday(id)
        advanceUntilIdle()
        assertThat(db.logs.value).isEmpty()
        assertThat(vm.state.value.habits.single().done).isFalse()
        assertThat(vm.state.value.notice).isEqualTo("No se pudo guardar. Vuelve a tocar.")

        vm.tapToday(id) // reintento: el toque fallido no quedó bloqueado como «en curso»
        advanceUntilIdle()
        assertThat(vm.state.value.habits.single().done).isTrue()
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
            val vm = today(journal = slowJournal)
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
            assertThat(vm.state.value.habits.single().done).isFalse()

            // Dos toques antes de que corra nada: el segundo se ignora porque el primero está en curso.
            vm.tapToday(id)
            vm.tapToday(id)
            runCurrent()
            assertThat(db.activeLogs()).hasSize(1)
            assertThat(vm.state.value.habits.single().done).isFalse() // la lista aún no se ha enterado

            // Tercer toque sobre la lista vieja: repite lo que el usuario ve (marcar), sin duplicar.
            vm.tapToday(id)
            advanceUntilIdle()
            assertThat(db.logs.value).hasSize(1)
            assertThat(vm.state.value.habits.single().done).isTrue()
            assertThat(vm.state.value.minutesToday).isEqualTo("HOY +30 min")

            // Con la lista al día, el siguiente toque desmarca.
            vm.tapToday(id)
            advanceUntilIdle()
            assertThat(db.activeLogs()).isEmpty()
            assertThat(vm.state.value.minutesToday).isEqualTo("HOY +0 min")
        }
    }

    // ---- Ayer (D-016) ----

    @Test
    fun `la pestana AYER marca ayer con la celebracion menor y sin dia que cuenta`() = runTest(dispatcher) {
        val id = onboard()
        dates.set(dec(7))
        val vm = today()
        collect(vm.state)
        with(vm.state.value) {
            assertThat(yesterdayTitle).isEqualTo("AYER · DOM 06 DIC  0/1")
            assertThat(yesterdayDot).isTrue()
            assertThat(yesterdayEditable).isTrue()
            assertThat(yesterdayClosedLine).isNull()
            assertThat(reviewAvailable).isTrue()
            assertThat(yesterdayHabits.map { it.id }).containsExactly(id)
        }

        vm.tapYesterday(id)
        assertThat(db.activeLogs().single().localDate).isEqualTo(dec(6))
        with(vm.state.value) {
            assertThat(yesterdayTitle).isEqualTo("AYER · DOM 06 DIC  1/1")
            assertThat(yesterdayDot).isFalse()
            assertThat(micro!!.late).isTrue()
            assertThat(micro.message).isEqualTo("+30 min a Cuerpo. Tarde, pero cuenta.")
            assertThat(fullDay).isFalse()
            assertThat(streak).isEqualTo(1)
        }
    }

    @Test
    fun `ayer cerrado por la revision queda en solo lectura`() = runTest(dispatcher) {
        onboard()
        dates.set(dec(7))
        assertThat(repos.review.confirm(ReviewDraft(dec(6), emptySet(), emptySet(), null, null))).isEqualTo(ReviewResult.Ok)
        val vm = today()
        collect(vm.state)
        with(vm.state.value) {
            assertThat(yesterdayEditable).isFalse()
            assertThat(yesterdayDot).isFalse()
            assertThat(yesterdayClosedLine).isEqualTo("Ayer ya está cerrado.")
            assertThat(reviewAvailable).isFalse()
            assertThat(yesterdayHabits).hasSize(1)
        }
    }

    @Test
    fun `el dia de alta ayer no tiene nada que marcar`() = runTest(dispatcher) {
        onboard()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.yesterdayDot).isFalse()
        assertThat(vm.state.value.yesterdayEditable).isFalse()
        assertThat(vm.state.value.yesterdayHabits).isEmpty()
    }

    @Test
    fun `un toque de la pestana AYER es tarde aunque el reloj vuelva a ese dia`() = runTest(dispatcher) {
        val id = onboard()
        dates.set(dec(7))
        val vm = today()
        collect(vm.state)
        val visible = vm.state.value.yesterdayDate!!
        // Un cambio de zona devuelve el reloj al día 6 antes de escribir: sigue siendo tarde.
        dates.set(dec(6))
        vm.toggle(id, visible, true, fromYesterdayTab = true)
        assertThat(vm.state.value.micro!!.late).isTrue()
        assertThat(vm.state.value.micro!!.haptic).isFalse()
        assertThat(vm.state.value.fullDay).isFalse()
    }

    @Test
    fun `la vibracion se consume una vez y la celebracion lleva su dia`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        vm.tapToday(id)
        val micro = vm.state.value.micro!!
        assertThat(micro.haptic).isTrue()
        assertThat(micro.date).isEqualTo(dec(6))
        vm.onMicroHaptic(micro.id)
        assertThat(vm.state.value.micro!!.haptic).isFalse()
    }

    @Test
    fun `con la fecha hacia atras las marcas posteriores no cuentan en la semana`() = runTest(dispatcher) {
        seedWithWeekly()
        val mom = repos.habit.observeHabits().first().single { it.habit.title == "Llamar a mamá" }.habit.id
        repos.log.setDone(mom, dec(6), true)
        dates.set(dec(5))
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.weekly.single().weekly).isEqualTo("0/2")
    }

    @Test
    fun `marcar hoy no es tarde y puede celebrar el dia`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        vm.tapToday(id)
        assertThat(vm.state.value.micro!!.late).isFalse()
        assertThat(vm.state.value.fullDay).isTrue()
    }

    @Test
    fun `hoy cambia de dia al cruzar la medianoche`() = runTest(dispatcher) {
        onboard()
        val vm = today()
        collect(vm.state)
        assertThat(vm.state.value.date).isEqualTo(dec(6))
        dates.set(dec(7))
        assertThat(vm.state.value.date).isEqualTo(dec(7))
        assertThat(vm.state.value.yesterdayDate).isEqualTo(dec(6))
    }

    // ---- Hábitos semanales ----

    @Test
    fun `los habitos semanales salen en ESTA SEMANA con su progreso`() = runTest(dispatcher) {
        seedWithWeekly()
        val mom = repos.habit.observeHabits().first().single { it.habit.title == "Llamar a mamá" }.habit.id
        val vm = today()
        collect(vm.state)
        // Domingo: solo «Planificar el día» toca en días fijos.
        assertThat(vm.state.value.habits.map { it.title }).containsExactly("Planificar el día")
        assertThat(vm.state.value.weekly.single().weekly).isEqualTo("0/2")

        vm.tapToday(mom)
        assertThat(vm.state.value.weekly.single().weekly).isEqualTo("1/2")
        assertThat(vm.state.value.weekly.single().weeklyMet).isFalse()
        // Un semanal no cuenta para el «HOY n/m» de los programados.
        assertThat(vm.state.value.todayCount).isEqualTo("0/1")
        // Pero sí para la racha: hoy ya tiene un registro.
        assertThat(vm.state.value.streak).isEqualTo(1)
    }

    // ---- Celebraciones ----

    @Test
    fun `marcar celebra con los minutos y el area`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        vm.tapToday(id)
        val micro = vm.state.value.micro!!
        assertThat(micro.habitId).isEqualTo(id)
        assertThat(micro.badge).isEqualTo("+30 min")
        assertThat(micro.message).isEqualTo("+30 min a Cuerpo. Esto se queda.")
        vm.onMicroShown(micro.id)
        assertThat(vm.state.value.micro).isNull()

        // Desmarcar no celebra.
        vm.tapToday(id)
        assertThat(vm.state.value.micro).isNull()
    }

    @Test
    fun `completar el dia celebra una sola vez por dia`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        vm.tapToday(id)
        assertThat(vm.state.value.fullDay).isTrue()
        assertThat(settings.value.value.fullDayCelebratedOn).isEqualTo(dec(6))
        vm.onFullDayShown()

        // Desmarcar y volver a marcar el mismo día no repite «DÍA QUE CUENTA».
        vm.tapToday(id)
        vm.tapToday(id)
        assertThat(vm.state.value.fullDay).isFalse()
    }

    @Test
    fun `completar ayer no celebra el dia`() = runTest(dispatcher) {
        val id = onboard()
        dates.set(dec(7))
        val vm = today()
        collect(vm.state)
        vm.tapYesterday(id)
        assertThat(vm.state.value.micro).isNotNull()
        assertThat(vm.state.value.fullDay).isFalse()
    }

    // ---- Sonido y evidencia (D-030) ----

    @Test
    fun `el primer habito suena dia que cuenta y el ultimo dia completo`() = runTest(dispatcher) {
        val a = onboard()
        repos.habit.create(
            HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(kotlinx.datetime.DayOfWeek.entries.toSet())),
        )
        val vm = today()
        collect(vm.state)
        val title = vm.state.value.habits.first { it.id == a }.title
        vm.tapToday(a)
        assertThat(sounds.played).containsExactly(CelebrationSound.DAY_COUNTS)
        assertThat(vm.state.value.dayCounts).isTrue()
        assertThat(vm.state.value.fullDay).isFalse()
        assertThat(vm.state.value.celebrationNotice!!.text).isEqualTo("$title · primera vez.")
        vm.onDayCountsShown()

        vm.tapToday(vm.state.value.habits.first { it.id != a }.id)
        assertThat(sounds.played).containsExactly(CelebrationSound.DAY_COUNTS, CelebrationSound.FULL_DAY).inOrder()
        assertThat(vm.state.value.dayCounts).isFalse()
        assertThat(vm.state.value.fullDay).isTrue()
        assertThat(vm.state.value.celebrationNotice!!.text).isEqualTo("Día completo. +50 min.")
        vm.onCelebrationNoticeShown(vm.state.value.celebrationNotice!!.id)
        assertThat(vm.state.value.celebrationNotice).isNull()
    }

    @Test
    fun `una marca que no es la primera ni completa suena marca`() = runTest(dispatcher) {
        val a = onboard()
        repos.habit.create(
            HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(kotlinx.datetime.DayOfWeek.entries.toSet())),
        )
        repos.habit.create(
            HabitDraft("Correr", Area.BODY, HabitType.ASPIRATIONAL, 20, Cadence.Days(kotlinx.datetime.DayOfWeek.entries.toSet())),
        )
        val vm = today()
        collect(vm.state)
        vm.tapToday(a)
        vm.tapToday(vm.state.value.habits.first { it.id != a }.id)
        assertThat(sounds.played.last()).isEqualTo(CelebrationSound.MARK)
    }

    @Test
    fun `sin sonido con Sonidos apagado o el movil en silencio`() = runTest(dispatcher) {
        val id = onboard()
        settings.setSoundsEnabled(false)
        val vm = today()
        collect(vm.state)
        vm.tapToday(id)
        assertThat(sounds.played).isEmpty()
        // La vibración se queda.
        assertThat(vm.state.value.micro!!.haptic).isTrue()

        settings.setSoundsEnabled(true)
        sounds.ringerAudible = false
        vm.tapToday(id)
        vm.tapToday(id)
        assertThat(sounds.played).isEmpty()
    }

    @Test
    fun `desmarcar y marcar tarde no suenan`() = runTest(dispatcher) {
        val id = onboard()
        dates.set(dec(7))
        val vm = today()
        collect(vm.state)
        vm.tapYesterday(id)
        assertThat(sounds.played).isEmpty()
        assertThat(vm.state.value.celebrationNotice).isNull()
        vm.tapYesterday(id)
        assertThat(sounds.played).isEmpty()
    }

    // ---- Añadir, editar y archivar ----

    @Test
    fun `añadir un habito con los valores por defecto`() = runTest(dispatcher) {
        onboard()
        val vm = today()
        collect(vm.state)
        vm.openNewHabit()
        with(vm.state.value.editor!!) {
            assertThat(isNew).isTrue()
            assertThat(errors).containsExactly(HabitDraftError.NAME_EMPTY)
            assertThat(draft.area).isEqualTo(Area.MIND)
            assertThat(draft.type).isEqualTo(HabitType.ASPIRATIONAL)
            assertThat(draft.minutes).isEqualTo(30)
        }
        vm.saveEditor() // sin nombre no guarda
        assertThat(repos.habit.observeHabits().first()).hasSize(1)

        vm.updateDraft(vm.state.value.editor!!.draft.copy(name = "Leer", cadence = Cadence.TimesPerWeek(3)))
        vm.saveEditor()
        assertThat(vm.state.value.editor).isNull()
        // Creado en domingo: semana parcial (D-020), d = 1 y ceil(3 × 1 / 7) = 1.
        assertThat(vm.state.value.weekly.single { it.title == "Leer" }.weekly).isEqualTo("0/1")
        assertThat(vm.state.value.weekly.single { it.title == "Leer" }.partialWeek).isTrue()
    }

    @Test
    fun `el nombre se corta a 40 caracteres mientras se escribe`() = runTest(dispatcher) {
        onboard()
        val vm = today()
        collect(vm.state)
        vm.openNewHabit()
        vm.updateDraft(vm.state.value.editor!!.draft.copy(name = "x".repeat(50)))
        assertThat(vm.state.value.editor!!.draft.name).hasLength(40)
    }

    @Test
    fun `editar abre la hoja con los valores actuales y guarda los cambios`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        vm.openEditHabit(id)
        val editor = vm.state.value.editor!!
        assertThat(editor.isNew).isFalse()
        assertThat(editor.draft.name).isEqualTo("Entrenar")
        vm.updateDraft(editor.draft.copy(name = "Correr", minutes = 45))
        vm.saveEditor()

        with(vm.state.value) {
            assertThat(habits.single().title).isEqualTo("Correr")
            assertThat(habits.single().subtitle).isEqualTo("Cuerpo · 45 min")
        }
    }

    @Test
    fun `archivar pide confirmacion y conserva las horas`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        vm.tapToday(id)
        vm.openEditHabit(id)
        vm.askArchive()
        assertThat(vm.state.value.editor!!.confirmArchive).isTrue()
        vm.cancelArchive()
        assertThat(vm.state.value.editor!!.confirmArchive).isFalse()

        vm.askArchive()
        vm.confirmArchive()
        assertThat(vm.state.value.editor).isNull()
        // Archivado desde mañana: hoy sigue en la lista y sus minutos se quedan.
        assertThat(vm.state.value.minutesToday).isEqualTo("HOY +30 min")
        dates.set(dec(7))
        assertThat(vm.state.value.habits).isEmpty()
    }

    // ---- Vacío y avisos ----

    @Test
    fun `sin perfil ni habitos hoy sale vacio y un toque no escribe nada`() = runTest(dispatcher) {
        val vm = today()
        collect(vm.state)
        with(vm.state.value) {
            assertThat(loading).isFalse()
            assertThat(habits).isEmpty()
            assertThat(weekly).isEmpty()
            assertThat(streak).isEqualTo(0)
            assertThat(planToday).isFalse()
        }
        vm.toggle("nada", dec(6), true)
        assertThat(db.logs.value).isEmpty()
    }

    @Test
    fun `el aviso se consume al mostrarse`() = runTest(dispatcher) {
        val id = onboard()
        dates.set(dec(7))
        val vm = today()
        collect(vm.state)
        // Lista de ayer (día 6) vista el día 7 y tocada cuando el reloj ya marca el 9: fuera de la ventana.
        dates.advanceClockOnly(dec(9))
        vm.tapYesterday(id)
        assertThat(vm.state.value.notice).isEqualTo("Ese día ya está cerrado.")
        vm.onNoticeShown()
        assertThat(vm.state.value.notice).isNull()
    }

    // ---- Revisión de Codex (Fase 3) ----

    @Test
    fun `el toque usa la fecha de la lista que se ve aunque el estado ya sea de otro dia`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        // Medianoche: el estado ya es del lunes 7, pero la fila tocada era la del domingo 6.
        dates.set(dec(7))
        vm.toggle(id, dec(6), true)
        assertThat(db.activeLogs().single().localDate).isEqualTo(dec(6))
    }

    @Test
    fun `una fila hecha muestra el area congelada en su registro`() = runTest(dispatcher) {
        val id = onboard()
        val vm = today()
        collect(vm.state)
        vm.tapToday(id)
        val current = draftOf(repos.habit.observeHabits().first().single(), dec(6))
        repos.habit.update(id, current.copy(area = Area.MIND, minutes = 60))
        assertThat(vm.state.value.habits.single().subtitle).isEqualTo("Cuerpo · 30 min")
    }

    @Test
    fun `marcar seguidas las dos ultimas filas celebra el dia una vez`() {
        val standard = StandardTestDispatcher()
        Dispatchers.setMain(standard)
        runTest(standard) {
            val a = onboard()
            repos.habit.create(
                HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(kotlinx.datetime.DayOfWeek.entries.toSet())),
            )
            val vm = today()
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
            val b = vm.state.value.habits.first { it.id != a }.id
            // Los dos toques salen antes de que Room publique el primero.
            vm.tapToday(a)
            vm.tapToday(b)
            advanceUntilIdle()
            assertThat(db.activeLogs()).hasSize(2)
            assertThat(vm.state.value.fullDay).isTrue()
        }
    }

    @Test
    fun `un doble toque en GUARDAR crea un solo habito`() = runTest(dispatcher) {
        onboard()
        val slow = object : HabitRepository by repos.habit {
            override suspend fun create(draft: HabitDraft): HabitWriteResult {
                delay(100)
                return repos.habit.create(draft)
            }
        }
        val vm = today(habits = slow)
        collect(vm.state)
        vm.openNewHabit()
        vm.updateDraft(vm.state.value.editor!!.draft.copy(name = "Leer"))
        vm.saveEditor()
        assertThat(vm.state.value.editor!!.canSave).isFalse()
        vm.saveEditor()
        advanceUntilIdle()
        assertThat(repos.habit.observeHabits().first()).hasSize(2)
    }

    @Test
    fun `la pestana AYER muestra los semanales de ayer y el punto solo mira los dias fijos`() = runTest(dispatcher) {
        seedWithWeekly()
        val plan = repos.habit.observeHabits().first().single { it.habit.title == "Planificar el día" }.habit.id
        repos.log.setDone(plan, dec(6), true)
        dates.set(dec(7))
        val vm = today()
        collect(vm.state)
        with(vm.state.value) {
            assertThat(yesterdayTitle).isEqualTo("AYER · DOM 06 DIC  1/1")
            assertThat(yesterdayDot).isFalse()
            assertThat(yesterdayWeekly.map { it.title }).containsExactly("Llamar a mamá")
            assertThat(yesterdayWeekly.single().weekly).isEqualTo("0/2")
        }
        val mom = vm.state.value.yesterdayWeekly.single().id
        vm.tapYesterday(mom)
        assertThat(db.activeLogs().map { it.localDate }).containsExactly(dec(6), dec(6))
        assertThat(vm.state.value.yesterdayWeekly.single().weekly).isEqualTo("1/2")
    }

    @Test
    fun `un semanal creado a mitad de semana muestra el objetivo exigible y semana parcial`() = runTest(dispatcher) {
        onboard()
        repos.habit.create(HabitDraft("Cena sin móvil", Area.FAMILY, HabitType.ASPIRATIONAL, 60, Cadence.TimesPerWeek(2)))
        val vm = today()
        collect(vm.state)
        // Creado el domingo: d = 1, ceil(2 × 1 / 7) = 1.
        val row = vm.state.value.weekly.single()
        assertThat(row.weekly).isEqualTo("0/1")
        assertThat(row.partialWeek).isTrue()
    }

    @Test
    fun `los ajustes por defecto son modo duro y pista sin ver`() {
        assertThat(LocalSettings()).isEqualTo(LocalSettings(hardMode = true, editHintSeen = false, fullDayCelebratedOn = null))
    }
}
