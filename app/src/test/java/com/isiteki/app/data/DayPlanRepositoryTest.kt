package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.local.SyncStatus
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.PlanResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.PlanCheck
import com.isiteki.app.domain.rules.dayPlanId
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.logId
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.junit.Test

// Plan de un día y hora del hábito (D-028) con la base en memoria. Hoy = miércoles 2026-12-09.
class DayPlanRepositoryTest {

    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)

    /** Onboarding con un hábito diario de 30 min; devuelve su id. */
    private suspend fun setUp(): String {
        assertThat(repos.profile.completeOnboarding(onboardingInput())).isInstanceOf(SetupResult.Ok::class.java)
        return repos.habit.observeHabits().first().single().habit.id
    }

    @Test
    fun `guardar un plan escribe la fila determinista y la reutiliza`() = runTest {
        val h = setUp()
        assertThat(repos.plan.save(DayPlan(h, dec(9), startTime = LocalTime(7, 0)))).isEqualTo(PlanResult.Ok)
        assertThat(repos.plan.save(DayPlan(h, dec(9), minutes = 45))).isEqualTo(PlanResult.Ok)
        val row = db.plans.value.values.single()
        assertThat(row.id).isEqualTo(dayPlanId(h, dec(9)))
        assertThat(row.sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        assertThat(row.sync.updatedAt).isGreaterThan(row.sync.createdAt)
        assertThat(repos.plan.observePlans().first()).containsExactly(DayPlan(h, dec(9), minutes = 45))
    }

    @Test
    fun `se rechaza el pasado, mas alla de manana, un dia que no toca y minutos fuera del limite`() = runTest {
        val h = setUp()
        val mondays = HabitDraft("Lunes", Area.MIND, HabitType.ASPIRATIONAL, 30, Cadence.Days(setOf(DayOfWeek.MONDAY)))
        repos.habit.create(mondays)
        val m = repos.habit.observeHabits().first().first { it.habit.title == "Lunes" }.habit.id

        assertThat(repos.plan.save(DayPlan(h, dec(8)))).isEqualTo(PlanResult.Rejected(h, PlanCheck.PAST))
        assertThat(repos.plan.save(DayPlan(h, dec(11)))).isEqualTo(PlanResult.Rejected(h, PlanCheck.TOO_FAR))
        assertThat(repos.plan.save(DayPlan(m, dec(10)))).isEqualTo(PlanResult.Rejected(m, PlanCheck.NOT_DUE))
        assertThat(repos.plan.save(DayPlan(h, dec(9), minutes = 65))).isEqualTo(PlanResult.Rejected(h, PlanCheck.MINUTES_OUT_OF_RANGE))
        assertThat(repos.plan.save(DayPlan("nope", dec(9)))).isEqualTo(PlanResult.UnknownHabit("nope"))
        // Un rechazo no escribe nada.
        assertThat(db.plans.value).isEmpty()
    }

    @Test
    fun `el plan del dia se guarda entero o no se guarda`() = runTest {
        val h = setUp()
        val ok = DayPlan(h, dec(10), startTime = LocalTime(6, 30))
        val bad = DayPlan(h, dec(9), minutes = 500)
        assertThat(repos.plan.saveAll(listOf(ok, bad))).isEqualTo(PlanResult.Rejected(h, PlanCheck.MINUTES_OUT_OF_RANGE))
        assertThat(db.plans.value).isEmpty()

        val before = db.transactions
        assertThat(repos.plan.saveAll(listOf(ok, DayPlan(h, dec(9), skipped = true)))).isEqualTo(PlanResult.Ok)
        assertThat(db.transactions).isEqualTo(before + 1)
        assertThat(db.plans.value).hasSize(2)
    }

    @Test
    fun `no se puede quitar un habito ya registrado ese dia`() = runTest {
        // Codex F2: el registro llega antes que el borrador que lo quita.
        val h = setUp()
        repos.log.setDone(h, dec(9), done = true)
        val other = DayPlan(h, dec(10), skipped = true)
        assertThat(repos.plan.saveAll(listOf(other, DayPlan(h, dec(9), skipped = true))))
            .isEqualTo(PlanResult.Rejected(h, PlanCheck.LOGGED))
        assertThat(db.plans.value).isEmpty()
        // Cambiar la hora o los minutos de un registrado sí vale; desmarcado, se puede quitar.
        assertThat(repos.plan.save(DayPlan(h, dec(9), minutes = 45))).isEqualTo(PlanResult.Ok)
        repos.log.setDone(h, dec(9), done = false)
        assertThat(repos.plan.save(DayPlan(h, dec(9), skipped = true))).isEqualTo(PlanResult.Ok)
    }

    @Test
    fun `un dia cerrado por la revision no se planifica aunque el reloj retroceda`() = runTest {
        // Codex F3: el miércoles se confirma la revisión del martes; el reloj vuelve al martes.
        val h = setUp()
        dates.set(dec(10))
        val review = ReviewDraft(dec(9), emptySet(), emptySet(), sleepHours = null, bestOfDay = null, mood = 3)
        assertThat(repos.review.confirm(review)).isEqualTo(ReviewResult.Ok)
        dates.set(dec(9))
        assertThat(repos.plan.save(DayPlan(h, dec(9), minutes = 45))).isEqualTo(PlanResult.Rejected(h, PlanCheck.CLOSED))
        assertThat(repos.plan.save(DayPlan(h, dec(10), minutes = 45))).isEqualTo(PlanResult.Ok)
    }

    @Test
    fun `si la medianoche cae a mitad del lote no se escribe nada`() = runTest {
        // Codex F3: el lote empieza el 9 y termina el 10, con el plan del 9 ya en el pasado.
        val h = setUp()
        val batch = listOf(DayPlan(h, dec(9), minutes = 45), DayPlan(h, dec(10), minutes = 20))
        dates.advanceAfterReads(1, dec(10))
        assertThat(repos.plan.saveAll(batch)).isEqualTo(PlanResult.Rejected(h, PlanCheck.PAST))
        assertThat(db.plans.value).isEmpty()
    }

    @Test
    fun `el registro congela los minutos del dia`() = runTest {
        val h = setUp()
        repos.plan.save(DayPlan(h, dec(9), minutes = 60))
        assertThat(repos.log.setDone(h, dec(9), done = true)).isEqualTo(LogResult.Ok)
        assertThat(db.logs.value.getValue(logId(h, dec(9))).minutes).isEqualTo(60)
        // Sin plan, los del hábito.
        dates.set(dec(10))
        repos.log.setDone(h, dec(10), done = true)
        assertThat(db.logs.value.getValue(logId(h, dec(10))).minutes).isEqualTo(30)
    }

    @Test
    fun `bajar los minutos del habito despues de planificar no deja registrar mas del maximo vigente`() = runTest {
        // Codex F1: hábito de 30 min (máximo 60), plan de 60; el hábito baja a 10 (máximo 20).
        val h = setUp()
        assertThat(repos.plan.save(DayPlan(h, dec(9), minutes = 60))).isEqualTo(PlanResult.Ok)
        val draft = draftOf(repos.habit.observeHabits().first().single(), dec(9))
        assertThat(repos.habit.update(h, draft.copy(minutes = 10))).isEqualTo(HabitWriteResult.Ok)
        assertThat(repos.log.setDone(h, dec(9), done = true)).isEqualTo(LogResult.Ok)
        assertThat(db.logs.value.getValue(logId(h, dec(9))).minutes).isEqualTo(20)
        // Lo ya registrado conserva su valor aunque el hábito vuelva a cambiar.
        repos.habit.update(h, draft.copy(minutes = 5))
        assertThat(db.logs.value.getValue(logId(h, dec(9))).minutes).isEqualTo(20)
    }

    @Test
    fun `registrar un quitado lo devuelve en la misma transaccion`() = runTest {
        val h = setUp()
        repos.plan.save(DayPlan(h, dec(9), minutes = 20, skipped = true))
        val before = db.transactions
        assertThat(repos.log.setDone(h, dec(9), done = true)).isEqualTo(LogResult.Ok)
        assertThat(db.transactions).isEqualTo(before + 1)
        assertThat(repos.plan.observePlans().first()).containsExactly(DayPlan(h, dec(9), minutes = 20, skipped = false))
        assertThat(db.logs.value.getValue(logId(h, dec(9))).minutes).isEqualTo(20)
    }

    @Test
    fun `quitar no cambia la semana ni la racha`() = runTest {
        val h = setUp()
        repos.log.setDone(h, dec(9), done = true)
        val before = repos.journal.observe().first()
        repos.plan.save(DayPlan(h, dec(10), skipped = true))
        // El plan no es parte de lo que leen semana y racha: los registros y hábitos no cambian.
        assertThat(repos.journal.observe().first()).isEqualTo(before)
        assertThat(db.activeLogs()).hasSize(1)
    }

    @Test
    fun `la revision de ayer congela los minutos del plan de ese dia`() = runTest {
        val h = setUp()
        repos.plan.save(DayPlan(h, dec(9), minutes = 50, skipped = true))
        dates.set(dec(10))
        val result = repos.review.confirm(ReviewDraft(dec(9), emptySet(), setOf(h), sleepHours = null, bestOfDay = null, mood = 3))
        assertThat(result).isEqualTo(ReviewResult.Ok)
        assertThat(db.logs.value.getValue(logId(h, dec(9))).minutes).isEqualTo(50)
        assertThat(db.plans.value.values.single().skipped).isFalse()
    }

    @Test
    fun `la hora por defecto se guarda al crear y al editar`() = runTest {
        val h = setUp()
        val draft = draftOf(repos.habit.observeHabits().first().single(), dec(9))
        assertThat(draft.startTime).isNull()
        assertThat(repos.habit.update(h, draft.copy(startTime = LocalTime(7, 0)))).isEqualTo(HabitWriteResult.Ok)
        assertThat(repos.habit.observeHabits().first().single().habit.startTime).isEqualTo(LocalTime(7, 0))

        repos.habit.create(draft.copy(name = "Leer", startTime = LocalTime(22, 15)))
        val read = repos.habit.observeHabits().first().first { it.habit.title == "Leer" }
        assertThat(read.habit.startTime).isEqualTo(LocalTime(22, 15))
        assertThat(draftOf(read, dec(9)).startTime).isEqualTo(LocalTime(22, 15))
    }

    @Test
    fun `los dias planificados se guardan como mucho 2 y sin pasado`() = runTest {
        val settings = FakeSettings()
        settings.markDayPlanned(dec(9), today = dec(9))
        settings.markDayPlanned(dec(10), today = dec(9))
        settings.markDayPlanned(dec(11), today = dec(10))
        assertThat(settings.observe().first().plannedDates).containsExactly(dec(10), dec(11))
    }
}
