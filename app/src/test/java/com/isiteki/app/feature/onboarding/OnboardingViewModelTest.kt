package com.isiteki.app.feature.onboarding

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitDraftError
import com.isiteki.app.domain.rules.OnboardingDraft
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.OnboardingStep
import com.isiteki.app.domain.rules.decodeDraft
import com.isiteki.app.domain.rules.encodeDraft
import com.isiteki.app.domain.rules.scheduleOn
import com.isiteki.app.navigation.finishPendingOnboarding
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeDraftStore
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.dec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(8)) // martes
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()
    private val drafts = FakeDraftStore(settings)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel(profiles: ProfileRepository = repos.profile) = OnboardingViewModel(profiles, drafts, dates)

    /** Pasa el paso 1 con nombre y fecha válidos. */
    private fun OnboardingViewModel.identity() {
        onBootDone()
        setName("Jesús")
        setBirthDate(LocalDate(2000, 1, 1))
        next()
    }

    /** Del paso actual al 7 con SIGUIENTE. */
    private fun OnboardingViewModel.toSummary() {
        while (state.value.step < OnboardingStep.SUMMARY) next()
    }

    @Test
    fun `la primera vez sale el arranque del sistema y empieza en el paso 1`() = runTest(dispatcher) {
        val vm = newViewModel()
        assertThat(vm.state.value.showBoot).isTrue()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.IDENTITY)
        vm.onBootDone()
        assertThat(vm.state.value.showBoot).isFalse()
    }

    @Test
    fun `no avanza sin nombre y fecha de nacimiento`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.onBootDone()
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.IDENTITY)

        vm.setName("Jesús")
        assertThat(vm.state.value.canNext).isFalse()
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.IDENTITY)

        vm.setBirthDate(dec(9)) // mañana: no vale
        assertThat(vm.state.value.canNext).isFalse()
        assertThat(vm.state.value.lifeWeek).isNull()

        vm.setBirthDate(LocalDate(2000, 1, 1))
        assertThat(vm.state.value.canNext).isTrue()
        // La semana de vida aparece en cuanto la fecha es válida.
        assertThat(vm.state.value.lifeWeek).isEqualTo(1407)
        assertThat(vm.state.value.totalWeeks).isEqualTo(4160)
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.FUTURE_SELF)
    }

    @Test
    fun `el paso 2 se puede saltar y el 1 no`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.onBootDone()
        assertThat(vm.state.value.canSkip).isFalse()
        vm.identity()
        assertThat(vm.state.value.canSkip).isTrue()
        vm.skip()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.HABITS)
        assertThat(vm.state.value.canSkip).isFalse()
    }

    @Test
    fun `exige al menos 3 habitos y avisa sin bloquear por encima de 6`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.identity()
        vm.next()
        val s = vm.state.value
        assertThat(s.step).isEqualTo(OnboardingStep.HABITS)
        assertThat(s.habits.count { it.selected }).isEqualTo(4)
        assertThat(s.habitCounter).isEqualTo("4 hábitos · 1 h 34 min de media al día")

        vm.toggleHabit("career_deep_work")
        vm.toggleHabit("family_call_mom")
        assertThat(vm.state.value.habitCounter).isEqualTo("Elige al menos 3.")
        assertThat(vm.state.value.canNext).isFalse()
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.HABITS)

        listOf("career_deep_work", "family_call_mom", "mind_read", "mind_sleep", "family_dinner").forEach(vm::toggleHabit)
        assertThat(vm.state.value.habitCounter).isEqualTo("Más de 6 al principio suele acabar en abandono.")
        assertThat(vm.state.value.canNext).isTrue()
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.SCHEDULE)
    }

    @Test
    fun `editar una plantilla y crear un habito propio`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.identity()
        vm.next()
        vm.openHabit("family_call_mom")
        assertThat(vm.state.value.editor!!.canArchive).isFalse()
        vm.updateEditor(vm.state.value.editor!!.draft.copy(name = "Llamar a papá", minutes = 15))
        vm.saveEditor()
        assertThat(vm.state.value.editor).isNull()
        assertThat(vm.state.value.habits.first { it.id == "family_call_mom" }.title).isEqualTo("Llamar a papá")

        vm.openNewHabit()
        vm.updateEditor(HabitDraft("Meditar", Area.MIND, com.isiteki.app.domain.model.HabitType.ASPIRATIONAL, 10, Cadence.TimesPerWeek(3)))
        vm.saveEditor()
        val custom = vm.state.value.habits.last()
        assertThat(custom.id).isEqualTo("propio-1")
        assertThat(custom.selected).isTrue()
        assertThat(custom.detail).isEqualTo("Mente · 10 min · 3 veces por semana")
    }

    @Test
    fun `el borrador sobrevive a recrear el ViewModel`() = runTest(dispatcher) {
        val first = newViewModel()
        first.identity()
        first.setPhrase(Area.BODY, "75 kg, corro 10 km sin parar")
        first.next() // paso 3
        first.toggleHabit("mind_read")
        first.next() // paso 4
        first.setEveningTime(LocalTime(22, 0))
        advanceUntilIdle()

        // La app se cierra a mitad: un ViewModel nuevo lee el mismo borrador.
        val second = newViewModel()
        advanceUntilIdle()
        val s = second.state.value
        assertThat(s.showBoot).isFalse()
        assertThat(s.step).isEqualTo(OnboardingStep.SCHEDULE)
        assertThat(s.name).isEqualTo("Jesús")
        assertThat(s.birthDate).isEqualTo(LocalDate(2000, 1, 1))
        assertThat(s.futureSelf.first { it.area == Area.BODY }.phrase).isEqualTo("75 kg, corro 10 km sin parar")
        assertThat(s.habits.first { it.id == "mind_read" }.selected).isTrue()
        assertThat(s.eveningTime).isEqualTo(LocalTime(22, 0))
    }

    @Test
    fun `atras vuelve al paso anterior sin perder lo escrito`() = runTest(dispatcher) {
        val vm = newViewModel()
        assertThat(vm.back()).isFalse() // en el paso 1 sale el sistema
        vm.identity()
        vm.setPhrase(Area.MIND, "Leo 20 libros")
        assertThat(vm.back()).isTrue()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.IDENTITY)
        assertThat(vm.state.value.name).isEqualTo("Jesús")
        vm.next()
        assertThat(vm.state.value.futureSelf.first { it.area == Area.MIND }.phrase).isEqualTo("Leo 20 libros")
    }

    @Test
    fun `editar desde el resumen vuelve al resumen con SIGUIENTE`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.identity()
        vm.toSummary()
        assertThat(vm.state.value.primaryLabel).isEqualTo("EMPEZAR")
        assertThat(vm.state.value.summary.map { it.text }).containsExactly(
            "Jesús · nacido el 01/01/2000 · semana 1.407 de 4.160",
            "Yo futuro: 0 de 4 áreas definidas",
            "4 hábitos · 1 h 34 min de media al día",
            "Mañana 08:00 · Noche 21:00 · avisos desactivados",
            "Modo duro: activado",
            "Compañero: pendiente",
        ).inOrder()

        vm.editStep(OnboardingStep.HABITS)
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.HABITS)
        vm.toggleHabit("mind_read")
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.SUMMARY)
        assertThat(vm.state.value.summary[2].text).isEqualTo("5 hábitos · 1 h 54 min de media al día")
    }

    @Test
    fun `el paso 6 se pasa con VINCULAR MAS TARDE y el 5 cambia el ejemplo`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.identity()
        repeat(3) { vm.next() }
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.HARD_MODE)
        assertThat(vm.state.value.hardModeExample).isEqualTo("Semana 1.407 de 4.160. Esta no vuelve. Hoy tocan 4 hábitos.")
        vm.setHardMode(false)
        assertThat(vm.state.value.hardModeExample).isEqualTo("Hoy tocan 4 hábitos. Empieza por el más fácil.")
        vm.next()
        assertThat(vm.state.value.primaryLabel).isEqualTo("VINCULAR MÁS TARDE")
        vm.next()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.SUMMARY)
    }

    @Test
    fun `EMPEZAR guarda todo y borra el borrador`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.identity()
        vm.setLifeHorizon(90)
        vm.setPhrase(Area.CAREER, "Vivo de mi propio proyecto")
        vm.setGoal(Area.CAREER, 1000)
        vm.next()
        vm.next() // hábitos por defecto
        vm.setReviewTime(LocalTime(7, 0))
        vm.setEveningTime(LocalTime(22, 30))
        vm.next()
        vm.setHardMode(false)
        vm.toSummary()
        vm.next() // EMPEZAR
        advanceUntilIdle()

        assertThat(vm.state.value.finished).isTrue()
        assertThat(drafts.saved).isNull()
        val profile = repos.profile.observeProfile().first()!!
        assertThat(profile.name).isEqualTo("Jesús")
        assertThat(profile.birthDate).isEqualTo(LocalDate(2000, 1, 1))
        assertThat(profile.startDate).isEqualTo(dec(8))
        assertThat(profile.reviewTime).isEqualTo(LocalTime(7, 0))
        assertThat(profile.lifeHorizonYears).isEqualTo(90)
        val habits = repos.habit.observeHabits().first()
        assertThat(habits.map { it.habit.title })
            .containsExactly("Planificar el día", "Entrenar", "Trabajo profundo", "Llamar a mamá").inOrder()
        assertThat(scheduleOn(habits[3].schedules, dec(8))!!.cadence).isEqualTo(Cadence.TimesPerWeek(2))
        assertThat(repos.profile.observeFutureSelf().first()).contains(FutureSelf(Area.CAREER, "Vivo de mi propio proyecto", 1000))
        assertThat(settings.value.value.hardMode).isFalse()
        assertThat(settings.value.value.eveningTime).isEqualTo(LocalTime(22, 30))
    }

    @Test
    fun `volver con Atras desde editar con 2 habitos no deja EMPEZAR (Codex F4-1)`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.identity()
        vm.toSummary()
        vm.editStep(OnboardingStep.HABITS)
        vm.toggleHabit("career_deep_work")
        vm.toggleHabit("family_call_mom")
        assertThat(vm.back()).isTrue()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.SUMMARY)
        assertThat(vm.state.value.canNext).isFalse()
        assertThat(vm.state.value.error).isEqualTo("Elige al menos 3 hábitos.")
        vm.next()
        advanceUntilIdle()
        assertThat(repos.profile.observeProfile().first()).isNull()
    }

    @Test
    fun `un borrador restaurado en el resumen sin nacimiento no deja EMPEZAR (Codex F4-1)`() = runTest(dispatcher) {
        drafts.saved = encodeDraft(OnboardingDraft(step = OnboardingStep.SUMMARY, name = "Neo"))
        val vm = newViewModel()
        advanceUntilIdle()
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.SUMMARY)
        assertThat(vm.state.value.canNext).isFalse()
        assertThat(vm.state.value.error).isEqualTo("Revisa tu fecha de nacimiento.")
        vm.next()
        advanceUntilIdle()
        assertThat(repos.profile.observeProfile().first()).isNull()
    }

    /** Del paso 1 al resumen con modo normal y noche a las 22:30 (valores distintos de los de serie). */
    private fun OnboardingViewModel.toSummaryWithCustomSettings() {
        identity()
        repeat(2) { next() }
        setEveningTime(LocalTime(22, 30))
        next()
        setHardMode(false)
        toSummary()
    }

    @Test
    fun `si la app muere entre Room y DataStore, el arranque termina el cierre (Codex F4-2)`() = runTest(dispatcher) {
        drafts.failNextFinish = true
        val vm = newViewModel()
        vm.toSummaryWithCustomSettings()
        vm.next()
        advanceUntilIdle()
        // Room confirmó; DataStore no: ajustes de serie y el borrador sigue.
        assertThat(repos.profile.observeProfile().first()).isNotNull()
        assertThat(drafts.saved).isNotNull()
        assertThat(settings.value.value.hardMode).isTrue()

        finishPendingOnboarding(repos.profile, drafts)
        assertThat(drafts.saved).isNull()
        assertThat(settings.value.value.hardMode).isFalse()
        assertThat(settings.value.value.eveningTime).isEqualTo(LocalTime(22, 30))
    }

    @Test
    fun `sin perfil el arranque no toca el borrador`() = runTest(dispatcher) {
        drafts.saved = encodeDraft(OnboardingDraft(name = "Neo", hardMode = false))
        finishPendingOnboarding(repos.profile, drafts)
        assertThat(drafts.saved).isNotNull()
        assertThat(settings.value.value.hardMode).isTrue()
    }

    @Test
    fun `un habito con el nombre de otro no se puede guardar (Codex F4-4)`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.identity()
        vm.next()
        val before = vm.state.value.habits.size
        vm.openNewHabit()
        vm.updateEditor(HabitDraft("  entrenar ", Area.BODY, HabitType.ASPIRATIONAL, 45, Cadence.Days(setOf(DayOfWeek.MONDAY))))
        assertThat(vm.state.value.editor!!.errors).contains(HabitDraftError.DUPLICATE_NAME)
        assertThat(vm.state.value.editor!!.canSave).isFalse()
        vm.saveEditor()
        assertThat(vm.state.value.habits).hasSize(before)
        vm.dismissEditor()

        // Editar «Entrenar» sin cambiarle el nombre no choca consigo mismo.
        vm.openHabit("body_train")
        assertThat(vm.state.value.editor!!.canSave).isTrue()
    }

    @Test
    fun `la hoja abierta sobrevive a que Android mate la app (Codex F4-5)`() = runTest(dispatcher) {
        val first = newViewModel()
        first.identity()
        first.next()
        first.openNewHabit()
        first.updateEditor(HabitDraft("Meditar", Area.MIND, HabitType.ASPIRATIONAL, 15, Cadence.TimesPerWeek(3)))
        advanceUntilIdle()

        val second = newViewModel()
        advanceUntilIdle()
        val editor = second.state.value.editor!!
        assertThat(editor.isNew).isTrue()
        assertThat(editor.draft.name).isEqualTo("Meditar")
        assertThat(editor.draft.minutes).isEqualTo(15)
        // Pendiente hasta GUARDAR.
        assertThat(second.state.value.habits.map { it.title }).doesNotContain("Meditar")
        second.saveEditor()
        assertThat(second.state.value.habits.last().title).isEqualTo("Meditar")
    }

    @Test
    fun `si falla la lectura del borrador se puede reintentar sin perderlo (Codex F4-6)`() = runTest(dispatcher) {
        val saved = encodeDraft(OnboardingDraft(step = OnboardingStep.FUTURE_SELF, name = "Neo", birthDate = LocalDate(2000, 1, 1)))
        drafts.saved = saved
        drafts.failNextLoad = true
        val vm = newViewModel()
        advanceUntilIdle()
        assertThat(vm.state.value.loading).isTrue()
        assertThat(vm.state.value.loadError).isNotNull()
        assertThat(drafts.saved).isEqualTo(saved)

        vm.retryLoad()
        advanceUntilIdle()
        assertThat(vm.state.value.loading).isFalse()
        assertThat(vm.state.value.name).isEqualTo("Neo")
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.FUTURE_SELF)
    }

    @Test
    fun `si falla el autoguardado se avisa y el siguiente cambio lo guarda (Codex F4-6)`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.identity()
        advanceUntilIdle()
        drafts.failNextSave = true
        vm.setPhrase(Area.MIND, "Leo")
        advanceUntilIdle()
        assertThat(vm.state.value.error).contains("borrador")
        assertThat(vm.state.value.futureSelf.first().phrase).isEqualTo("Leo") // sigue en memoria

        vm.setPhrase(Area.MIND, "Leo 20 libros")
        advanceUntilIdle()
        assertThat(vm.state.value.error).isNull()
        assertThat(decodeDraft(drafts.saved)!!.futureSelf.first().phrase).isEqualTo("Leo 20 libros")
    }

    @Test
    fun `el ejemplo del modo duro cuenta solo los habitos que tocan hoy (Codex F4-10)`() = runTest(dispatcher) {
        dates.set(dec(13)) // domingo
        val vm = newViewModel()
        vm.identity()
        vm.next()
        listOf("mind_plan_day", "body_train", "career_deep_work", "family_call_mom").forEach(vm::toggleHabit)
        listOf("Lunes A", "Lunes B", "Lunes C").forEach { name ->
            vm.openNewHabit()
            vm.updateEditor(HabitDraft(name, Area.MIND, HabitType.ASPIRATIONAL, 10, Cadence.Days(setOf(DayOfWeek.MONDAY))))
            vm.saveEditor()
        }
        repeat(2) { vm.next() }
        assertThat(vm.state.value.step).isEqualTo(OnboardingStep.HARD_MODE)
        assertThat(vm.state.value.hardModeExample).endsWith("Hoy no toca ningún hábito.")
    }

    @Test
    fun `un fallo al empezar no deja el onboarding guardando para siempre`() = runTest(dispatcher) {
        var fail = true
        val flaky = object : ProfileRepository by repos.profile {
            override suspend fun completeOnboarding(input: OnboardingInput): SetupResult {
                if (fail) {
                    fail = false
                    error("disco lleno")
                }
                return repos.profile.completeOnboarding(input)
            }
        }
        val vm = newViewModel(flaky)
        vm.toSummaryWithCustomSettings()
        vm.next()
        advanceUntilIdle()
        assertThat(vm.state.value.saving).isFalse()
        assertThat(vm.state.value.finished).isFalse()
        assertThat(vm.state.value.error).isNotNull()
        assertThat(repos.profile.observeProfile().first()).isNull()
        // «No se cambió nada» también vale para los ajustes y el borrador (Codex F4-2).
        assertThat(settings.value.value.hardMode).isTrue()
        assertThat(settings.value.value.eveningTime).isEqualTo(LocalTime(21, 0))
        assertThat(drafts.saved).isNotNull()

        vm.next()
        advanceUntilIdle()
        assertThat(vm.state.value.finished).isTrue()
    }
}
