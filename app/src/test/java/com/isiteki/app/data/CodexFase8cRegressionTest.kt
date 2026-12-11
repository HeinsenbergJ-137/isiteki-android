package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.MonthReflection
import com.isiteki.app.domain.repository.MonthPlanResult
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.MonthPrepError
import com.isiteki.app.domain.rules.monthPrepDraft
import com.isiteki.app.domain.rules.prepLeadCandidates
import com.isiteki.app.domain.rules.validateMonthPrep
import com.isiteki.app.testing.EVERY_DAY
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Test

// Regresiones de la revisión de Codex de la Fase 8.2 (docs/audit/codex-fase8c-review.md).
class CodexFase8cRegressionTest {

    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)
    private val dec2026 = YearMonth(2026, 12)
    private val jan2027 = YearMonth(2027, 1)
    private val reading = HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(EVERY_DAY))

    /** «Entrenar» (onboarding) y «Leer», diarios desde el 1 de diciembre. Devuelve sus ids. */
    private suspend fun setUp(): Pair<String, String> {
        repos.profile.completeOnboarding(onboardingInput(birthDate = LocalDate(1995, 6, 15)))
        repos.habit.create(reading)
        val all = repos.habit.observeHabits().first().map { it.habit }
        return all.first { it.title == "Entrenar" }.id to all.first { it.title == "Leer" }.id
    }

    /** El formulario tal como se abre hoy (`monthPrepDraft` sobre la foto de la transacción). */
    private suspend fun draft(month: YearMonth): MonthPrep {
        val snap = repos.monthPlan.loadPrepSnapshot(month)
        return checkNotNull(monthPrepDraft(month, snap.habits, snap.plan, snap.today, snap.lastReviewed, ending = snap.currentPlan))
    }

    private suspend fun plan(month: YearMonth) = repos.monthPlan.observePlans().first().firstOrNull { it.month == month }

    // ---- Hallazgo 1 ----

    @Test
    fun `hallazgo 1 - un formulario abierto no pisa el protagonista que se eligio despues en Mes`() = runTest {
        val (_, read) = setUp()
        dates.set(LocalDate(2027, 1, 3))
        val opened = draft(jan2027)
        assertThat(opened.lead).isNull()
        assertThat(repos.monthPlan.setLead(jan2027, read)).isEqualTo(MonthPlanResult.Ok)

        assertThat(repos.monthPlan.prepare(opened.copy(mantra = "Calma"))).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(jan2027)?.leadHabitId).isEqualTo(read)
        assertThat(plan(jan2027)?.mantra).isEqualTo("Calma")
    }

    @Test
    fun `hallazgo 1 - si el formulario y Mes eligen protagonistas distintos, STALE y no se escribe`() = runTest {
        val (train, read) = setUp()
        dates.set(LocalDate(2027, 1, 3))
        val opened = draft(jan2027)
        repos.monthPlan.setLead(jan2027, read)
        val before = db.monthPlans()

        assertThat(repos.monthPlan.prepare(opened.copy(lead = train)))
            .isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.STALE)))
        assertThat(db.monthPlans()).isEqualTo(before)
        // Si los dos eligen el mismo, no hay choque.
        assertThat(repos.monthPlan.prepare(opened.copy(lead = read))).isEqualTo(MonthPlanResult.Ok)
    }

    // ---- Hallazgo 2 ----

    @Test
    fun `hallazgo 2 - un LISTO guardado el 31 y reenviado el 1 es un reintento sin escrituras`() = runTest {
        setUp()
        dates.set(dec(31))
        val sent = draft(jan2027).copy(reflection = MonthReflection(focus = 7))
        assertThat(repos.monthPlan.prepare(sent)).isEqualTo(MonthPlanResult.Ok)
        val saved = db.monthPlans()
        assertThat(saved.getValue(dec2026).reflectionFocus).isEqualTo(7)

        dates.set(LocalDate(2027, 1, 1))
        assertThat(repos.monthPlan.prepare(sent)).isEqualTo(MonthPlanResult.Ok)
        assertThat(db.monthPlans()).isEqualTo(saved)
        // Una reflexión distinta nunca toca diciembre desde enero.
        assertThat(repos.monthPlan.prepare(sent.copy(reflection = MonthReflection(focus = 9))))
            .isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.REFLECTION_NOT_ALLOWED)))
        assertThat(db.monthPlans()).isEqualTo(saved)
    }

    // ---- Hallazgo 3 ----

    @Test
    fun `hallazgo 3 - un alta posterior a todo el mes no puede ser protagonista y una del ultimo dia si`() {
        val train = habit("h1")
        val feb = habit("h2", createdOn = LocalDate(2027, 2, 1))
        val lastDay = habit("h3", createdOn = LocalDate(2027, 1, 31))
        // Archivo que aún no vale y que SIGUE deshace.
        val revived = habit("h4", archivedOn = LocalDate(2027, 1, 1))
        val existing = listOf(train, feb, lastDay, revived)
        val today = LocalDate(2027, 1, 3)
        val prep = checkNotNull(monthPrepDraft(jan2027, existing, null, today, null))
        val keepAll = prep.copy(habits = prep.habits.map { it.copy(keep = true) })
        assertThat(prepLeadCandidates(keepAll, existing, today)).containsExactly("h1", "h3").inOrder()

        val withFuture = keepAll.copy(lead = "h2")
        assertThat(validateMonthPrep(withFuture, existing, today, null)).contains(MonthPrepError.UNKNOWN_LEAD)
        assertThat(validateMonthPrep(keepAll.copy(lead = "h3"), existing, today, null)).doesNotContain(MonthPrepError.UNKNOWN_LEAD)
        // Al preparar el mes siguiente, un archivo del día 1 que SIGUE deshace vuelve a valer.
        val next = checkNotNull(monthPrepDraft(jan2027, existing, null, dec(26), null))
        val nextKeep = next.copy(habits = next.habits.map { it.copy(keep = true) })
        assertThat(prepLeadCandidates(nextKeep, existing, dec(26))).contains("h4")
    }

    // ---- Hallazgo 4 ----

    @Test
    fun `hallazgo 4 - SALTAR conserva la reflexion guardada y vaciarla con SIGUIENTE la borra`() = runTest {
        setUp()
        dates.set(dec(26))
        assertThat(repos.monthPlan.prepare(draft(jan2027).copy(reflection = MonthReflection(focus = 7)))).isEqualTo(MonthPlanResult.Ok)

        val reopened = draft(jan2027)
        assertThat(reopened.reflection).isEqualTo(MonthReflection(focus = 7))
        assertThat(repos.monthPlan.prepare(reopened.copy(reflection = null))).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(dec2026)?.reflection).isEqualTo(MonthReflection(focus = 7))

        assertThat(repos.monthPlan.prepare(draft(jan2027).copy(reflection = MonthReflection()))).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(dec2026)?.reflection).isNull()
    }

    @Test
    fun `hallazgo 4 - una reflexion vacia sin nada guardado no crea fila`() = runTest {
        setUp()
        dates.set(dec(26))
        assertThat(repos.monthPlan.prepare(draft(jan2027).copy(reflection = MonthReflection()))).isEqualTo(MonthPlanResult.Ok)
        assertThat(db.monthPlans().keys).containsExactly(jan2027)
    }

    // ---- Hallazgo 11 ----

    @Test
    fun `hallazgo 11 - setLead sin perfil no escribe y quitar sin protagonista tampoco`() = runTest {
        assertThat(repos.monthPlan.setLead(dec2026, null)).isEqualTo(MonthPlanResult.NoProfile)
        assertThat(db.monthPlans()).isEmpty()
        setUp()
        assertThat(repos.monthPlan.setLead(dec2026, null)).isEqualTo(MonthPlanResult.Ok)
        assertThat(db.monthPlans()).isEmpty()
    }
}
