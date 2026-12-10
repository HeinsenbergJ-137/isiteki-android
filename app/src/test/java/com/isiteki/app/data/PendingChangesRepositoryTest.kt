package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.PendingHabitChange
import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.MonthPlanResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.MonthHabitChoice
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.MonthPrepError
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.isDueOn
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth
import org.junit.Test

// Cambios preparados resueltos por fecha con la base en memoria: los escenarios de la revisión de
// Codex de la Fase 6 (D-031, docs/audit/codex-fase6-review-2026-12-09.md).
class PendingChangesRepositoryTest {

    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)
    private val jan2027 = YearMonth(2027, 1)
    private val jan1 = LocalDate(2027, 1, 1)
    private val reading = HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(setOf(DayOfWeek.MONDAY)))

    /** Onboarding el 1 de diciembre con «Entrenar» (Cuerpo, 30 min, diario); devuelve su id. */
    private suspend fun setUp(): String {
        repos.profile.completeOnboarding(onboardingInput())
        return repos.habit.observeHabits().first().single().habit.id
    }

    private suspend fun item(id: String) = repos.habit.observeHabits().first().single { it.habit.id == id }

    private suspend fun choice(id: String, keep: Boolean = true, change: (HabitDraft) -> HabitDraft = { it }) =
        MonthHabitChoice(id, keep, change(draftOf(item(id), dates.currentDate())))

    /** El 26 de diciembre prepara enero con [habits] y [added]. */
    private suspend fun prepareJanuary(habits: List<MonthHabitChoice>, added: List<HabitDraft> = emptyList()) {
        dates.set(dec(26))
        assertThat(repos.monthPlan.prepare(MonthPrep(jan2027, null, emptyList(), habits, added))).isEqualTo(MonthPlanResult.Ok)
    }

    private fun log(date: LocalDate) = db.logs.value.values.single { it.localDate == date && !it.sync.isDeleted }

    @Test
    fun `Codex 1 y 2 - cada registro congela los valores de su dia, en cualquier orden`() = runTest {
        val train = setUp()
        prepareJanuary(listOf(choice(train) { it.copy(minutes = 60, area = Area.MIND) }))
        dates.set(jan1)

        // Codex 2: la marca del día 1 ya vale 60 min en Mente, sin esperar a ningún observador.
        assertThat(repos.log.markDone(train, jan1)).isEqualTo(DoneResult.Created(60))
        // Codex 1: AYER (31, abierto) sigue valiendo 30 min en Cuerpo.
        assertThat(repos.log.setDone(train, dec(31), true)).isEqualTo(LogResult.Ok)

        assertThat(log(jan1).minutes to log(jan1).areaAtLog).isEqualTo(60 to Area.MIND)
        assertThat(log(dec(31)).minutes to log(dec(31)).areaAtLog).isEqualTo(30 to Area.BODY)
    }

    @Test
    fun `Codex 1 - la revision del 31 hecha el dia 1 congela los valores del 31`() = runTest {
        val train = setUp()
        prepareJanuary(listOf(choice(train) { it.copy(minutes = 60, area = Area.MIND) }))
        dates.set(jan1)

        val draft = ReviewDraft(dec(31), emptySet(), setOf(train), sleepHours = 7f, bestOfDay = null, mood = 3)
        assertThat(repos.review.confirm(draft)).isEqualTo(ReviewResult.Ok)

        assertThat(log(dec(31)).minutes to log(dec(31)).areaAtLog).isEqualTo(30 to Area.BODY)
    }

    @Test
    fun `Codex 5 - una edicion normal de otro campo sobrevive al dia 1`() = runTest {
        val train = setUp()
        prepareJanuary(listOf(choice(train) { it.copy(minutes = 60) }))
        dates.set(dec(28))
        assertThat(repos.habit.update(train, draftOf(item(train), dec(28)).copy(startTime = LocalTime(9, 0))))
            .isEqualTo(HabitWriteResult.Ok)

        val habit = item(train).habit
        assertThat(habit.pending).isEqualTo(PendingHabitChange(jan1, minutes = 60))
        assertThat(habitOn(habit, jan1).startTime).isEqualTo(LocalTime(9, 0))
        assertThat(habitOn(habit, jan1).minutes).isEqualTo(60)
    }

    @Test
    fun `Codex 6 - con FUERA para enero, en diciembre se edita y se adelanta el archivo`() = runTest {
        val train = setUp()
        repos.habit.create(reading)
        val readId = repos.habit.observeHabits().first().single { it.habit.title == "Leer" }.habit.id
        prepareJanuary(listOf(choice(train), choice(readId, keep = false)))
        dates.set(dec(28))

        assertThat(repos.habit.update(readId, draftOf(item(readId), dec(28)).copy(minutes = 25))).isEqualTo(HabitWriteResult.Ok)
        assertThat(item(readId).habit.archivedOn).isEqualTo(jan1)
        assertThat(repos.habit.archive(readId)).isEqualTo(HabitWriteResult.Ok)
        assertThat(item(readId).habit.archivedOn).isEqualTo(dec(28))
        assertThat(repos.habit.archive(readId)).isEqualTo(HabitWriteResult.AlreadyArchived)
    }

    @Test
    fun `Codex 6 - editar en diciembre los dias de un alta de enero vale desde su alta`() = runTest {
        val train = setUp()
        prepareJanuary(listOf(choice(train)), added = listOf(reading))
        val readId = repos.habit.observeHabits().first().single { it.habit.title == "Leer" }.habit.id
        dates.set(dec(28))

        val fridays = Cadence.Days(setOf(DayOfWeek.FRIDAY))
        assertThat(repos.habit.update(readId, draftOf(item(readId), dec(28)).copy(cadence = fridays))).isEqualTo(HabitWriteResult.Ok)

        val read = item(readId)
        assertThat(read.schedules.map { it.effectiveFrom to it.cadence }).containsExactly(jan1 to fridays)
        assertThat(isDueOn(read, jan1)).isTrue() // viernes 1
        assertThat(isDueOn(read, LocalDate(2027, 1, 4))).isFalse() // lunes 4
    }

    @Test
    fun `Codex 7 - un reintento de LISTO no falla ni duplica y un formulario caducado se rechaza`() = runTest {
        val train = setUp()
        dates.set(dec(26))
        val prep = MonthPrep(jan2027, "Calma", emptyList(), listOf(choice(train)), added = listOf(reading))
        assertThat(repos.monthPlan.prepare(prep)).isEqualTo(MonthPlanResult.Ok)
        val rows = db.habits.value

        // El mismo LISTO otra vez (reintento): Ok, sin escribir y sin un segundo «Leer».
        assertThat(repos.monthPlan.prepare(prep)).isEqualTo(MonthPlanResult.Ok)
        assertThat(db.habits.value).isEqualTo(rows)
        // Otro formulario abierto antes de esa preparación no la sobrescribe.
        val stale = prep.copy(mantra = "Otra", added = emptyList())
        assertThat(repos.monthPlan.prepare(stale)).isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.STALE)))
        assertThat(repos.monthPlan.observePlans().first().single().mantra).isEqualTo("Calma")
        // Re-preparar sobre la versión guardada sí vale.
        val opened = repos.monthPlan.observePlans().first().single().preparedAtMillis
        assertThat(repos.monthPlan.prepare(stale.copy(openedPreparedAt = opened))).isEqualTo(MonthPlanResult.Ok)
        // Abierto el 7 de enero y guardado el 8: ya no toca preparar enero.
        dates.set(LocalDate(2027, 1, 8))
        assertThat(repos.monthPlan.prepare(stale.copy(openedPreparedAt = opened)))
            .isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.MONTH_NOT_PREPARABLE)))
    }

    @Test
    fun `segunda pasada 1 - otro formulario con un alta del mismo nombre y otros minutos da STALE`() = runTest {
        val train = setUp()
        dates.set(dec(26))
        // Dos formularios abiertos sobre la misma versión (sin preparar), con «Leer» en la misma posición.
        val first = MonthPrep(jan2027, "Calma", emptyList(), listOf(choice(train)), added = listOf(reading))
        val second = first.copy(added = listOf(reading.copy(minutes = 45)))
        assertThat(repos.monthPlan.prepare(first)).isEqualTo(MonthPlanResult.Ok)
        val rows = db.habits.value

        assertThat(repos.monthPlan.prepare(second)).isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.STALE)))
        assertThat(db.habits.value).isEqualTo(rows)
        assertThat(repos.habit.observeHabits().first().single { it.habit.title == "Leer" }.habit.minutes).isEqualTo(20)
    }
}
