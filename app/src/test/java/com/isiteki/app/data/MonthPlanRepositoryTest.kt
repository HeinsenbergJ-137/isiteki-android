package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.local.SyncStatus
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.MonthGoal
import com.isiteki.app.domain.model.PendingHabitChange
import com.isiteki.app.domain.repository.DayNoteResult
import com.isiteki.app.domain.repository.MonthPlanResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.rules.DayNoteCheck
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

// Plan del mes, «Prepara el mes» y «lo mejor del día» (D-031) con la base en memoria.
class MonthPlanRepositoryTest {

    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(26))
    private val repos = db.repositories(dates)
    private val jan2027 = YearMonth(2027, 1)
    private val jan1 = LocalDate(2027, 1, 1)
    private val reading = HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(setOf(DayOfWeek.MONDAY)))

    /** Onboarding con «Entrenar», diario, 30 min; devuelve su id. */
    private suspend fun setUp(): String {
        repos.profile.completeOnboarding(onboardingInput())
        return repos.habit.observeHabits().first().single().habit.id
    }

    private suspend fun choice(id: String, keep: Boolean = true, change: (HabitDraft) -> HabitDraft = { it }): MonthHabitChoice {
        val item = repos.habit.observeHabits().first().single { it.habit.id == id }
        return MonthHabitChoice(id, keep, change(draftOf(item, dates.currentDate())))
    }

    @Test
    fun `LISTO del mes siguiente guarda el plan y deja los cambios para el dia 1`() = runTest {
        dates.set(dec(1))
        val train = setUp()
        dates.set(dec(26))
        val prep = MonthPrep(
            jan2027,
            mantra = " Una cosa a la vez. ",
            goals = listOf("API", null, "Correr 10 km"),
            habits = listOf(choice(train) { it.copy(minutes = 45, startTime = LocalTime(7, 0)) }),
            added = listOf(reading),
        )

        assertThat(repos.monthPlan.prepare(prep)).isEqualTo(MonthPlanResult.Ok)

        val plan = repos.monthPlan.observePlans().first().single()
        assertThat(plan.mantra).isEqualTo("Una cosa a la vez.")
        assertThat(plan.goals).containsExactly(MonthGoal(0, "API"), MonthGoal(2, "Correr 10 km")).inOrder()
        assertThat(plan.preparedAtMillis).isNotNull()
        val habits = repos.habit.observeHabits().first()
        val trainNow = habits.single { it.habit.id == train }.habit
        assertThat(trainNow.minutes).isEqualTo(30) // diciembre sigue igual
        assertThat(trainNow.pending).isEqualTo(PendingHabitChange(jan1, minutes = 45, startTime = LocalTime(7, 0)))
        val newOne = habits.single { it.habit.title == "Leer" }
        assertThat(newOne.habit.createdOn).isEqualTo(jan1)
        assertThat(newOne.habit.sortOrder).isEqualTo(1)
        assertThat(isDueOn(newOne, dec(28))).isFalse()
        assertThat(db.habits.value.values.all { it.sync.syncStatus == SyncStatus.PENDING }).isTrue()
    }

    @Test
    fun `los pendientes valen desde el dia 1 sin reescribir la fila, y FUERA archiva el dia 1`() = runTest {
        dates.set(dec(1))
        val train = setUp()
        repos.habit.create(reading)
        val readId = repos.habit.observeHabits().first().single { it.habit.title == "Leer" }.habit.id
        dates.set(dec(26))
        val prep = MonthPrep(jan2027, null, emptyList(), listOf(choice(train) { it.copy(minutes = 45) }, choice(readId, keep = false)))
        assertThat(repos.monthPlan.prepare(prep)).isEqualTo(MonthPlanResult.Ok)
        val rowsAfterPrep = db.habits.value

        // Codex 9: llegar al día 1 no reescribe nada (ni toca `updated_at`): la fecha resuelve los valores.
        dates.set(jan1)
        assertThat(db.habits.value).isEqualTo(rowsAfterPrep)
        val habits = repos.habit.observeHabits().first()
        val trainNow = habits.single { it.habit.id == train }.habit
        assertThat(habitOn(trainNow, dec(31)).minutes).isEqualTo(30)
        assertThat(habitOn(trainNow, jan1).minutes).isEqualTo(45)
        assertThat(habits.single { it.habit.id == readId }.habit.archivedOn).isEqualTo(jan1)
    }

    @Test
    fun `segunda pasada 2 - la foto de Prepara el mes se lee en una transaccion con habitos, revision y plan`() = runTest {
        val train = setUp()
        repos.monthPlan.setMantra(YearMonth(2026, 12), "Calma")
        val prep = MonthPrep(jan2027, "Enero", emptyList(), listOf(choice(train)), added = listOf(reading))
        assertThat(repos.monthPlan.prepare(prep)).isEqualTo(MonthPlanResult.Ok)
        val before = db.transactions

        val snap = repos.monthPlan.loadPrepSnapshot(jan2027)

        assertThat(db.transactions).isEqualTo(before + 1)
        assertThat(snap.today).isEqualTo(dec(26))
        assertThat(snap.lastReviewed).isNull()
        // El plan y el alta que escribió el mismo LISTO salen juntos.
        assertThat(snap.plan?.mantra).isEqualTo("Enero")
        assertThat(snap.plan?.preparedAtMillis).isNotNull()
        assertThat(snap.habits.map { it.habit.title }).containsExactly("Entrenar", "Leer")
        assertThat(snap.currentPlan?.mantra).isEqualTo("Calma")
    }

    @Test
    fun `un LISTO no valido no escribe nada`() = runTest {
        val train = setUp()
        val before = db.habits.value
        val prep = MonthPrep(jan2027, "x".repeat(41), emptyList(), listOf(choice(train, keep = false)))

        val result = repos.monthPlan.prepare(prep)

        assertThat(result).isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.MANTRA_TOO_LONG, MonthPrepError.NO_HABITS)))
        assertThat(db.habits.value).isEqualTo(before)
        assertThat(db.monthPlans()).isEmpty()
    }

    @Test
    fun `mantra y objetivos solo se tocan en el mes en curso`() = runTest {
        setUp()
        val december = YearMonth(2026, 12)
        assertThat(repos.monthPlan.setMantra(december, "Calma")).isEqualTo(MonthPlanResult.Ok)
        assertThat(repos.monthPlan.setMantra(jan2027, "Calma")).isEqualTo(MonthPlanResult.NotEditable)
        assertThat(repos.monthPlan.setMantra(december, "x".repeat(41)))
            .isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.MANTRA_TOO_LONG)))
        assertThat(repos.monthPlan.setGoalDone(december, 0, true)).isEqualTo(MonthPlanResult.UnknownGoal)

        val plan = repos.monthPlan.observePlans().first().single()
        assertThat(plan.mantra).isEqualTo("Calma")
        assertThat(plan.preparedAtMillis).isNull() // escribir el mantra no prepara el mes
    }

    @Test
    fun `marcar un objetivo logrado no toca ni horas ni registros`() = runTest {
        val train = setUp()
        dates.set(LocalDate(2027, 1, 2))
        repos.monthPlan.prepare(MonthPrep(jan2027, null, listOf("API"), listOf(choice(train))))
        val logsBefore = db.logs.value

        assertThat(repos.monthPlan.setGoalDone(jan2027, 0, true)).isEqualTo(MonthPlanResult.Ok)

        assertThat(repos.monthPlan.observePlans().first().single().goals.single().done).isTrue()
        assertThat(db.logs.value).isEqualTo(logsBefore)
    }

    @Test
    fun `lo mejor del dia se escribe hoy y ayer abierto y se borra dejando la fila vacia`() = runTest {
        dates.set(dec(1))
        setUp()
        dates.set(dec(9))
        assertThat(repos.dayNote.setBestOfDay(dec(9), "  Terminé\nla API ")).isEqualTo(DayNoteResult.Ok)
        assertThat(repos.dayNote.setBestOfDay(dec(8), "Ayer")).isEqualTo(DayNoteResult.Ok)
        assertThat(repos.dayNote.setBestOfDay(dec(7), "Antes")).isEqualTo(DayNoteResult.Rejected(DayNoteCheck.OUT_OF_WINDOW))
        assertThat(
            repos.dayNote.observeNotes().first(),
        ).containsExactly(DayNote(dec(8), "Ayer"), DayNote(dec(9), "Terminé la API")).inOrder()

        assertThat(repos.dayNote.setBestOfDay(dec(9), "   ")).isEqualTo(DayNoteResult.Ok)
        assertThat(repos.dayNote.observeNotes().first()).containsExactly(DayNote(dec(8), "Ayer"))
        assertThat(db.dayNotes()[dec(9)]!!.bestOfDay).isEmpty()
        assertThat(repos.dayNote.setBestOfDay(dec(7), null)).isEqualTo(DayNoteResult.Rejected(DayNoteCheck.OUT_OF_WINDOW))
    }

    @Test
    fun `la revision cierra ayer para lo mejor del dia y lo escribe en day_notes`() = runTest {
        dates.set(dec(1))
        setUp()
        dates.set(dec(9))
        repos.dayNote.setBestOfDay(dec(8), "Escrito por la noche")
        val draft = ReviewDraft(dec(8), emptySet(), emptySet(), sleepHours = 7f, bestOfDay = "Cena con amigos", mood = 3)

        assertThat(repos.review.confirm(draft)).isEqualTo(ReviewResult.Ok)

        assertThat(repos.dayNote.observeNotes().first()).containsExactly(DayNote(dec(8), "Cena con amigos"))
        assertThat(db.reviews.value.values.single().memorableMoment).isNull() // la columna antigua ya no se usa
        assertThat(repos.dayNote.setBestOfDay(dec(8), "Tarde")).isEqualTo(DayNoteResult.Rejected(DayNoteCheck.CLOSED))
    }
}
