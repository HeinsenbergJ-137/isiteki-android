package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.LifeMark
import com.isiteki.app.domain.model.MonthReflection
import com.isiteki.app.domain.repository.LifeMarkResult
import com.isiteki.app.domain.repository.MonthPlanResult
import com.isiteki.app.domain.rules.LifeMarkError
import com.isiteki.app.domain.rules.MonthHabitChoice
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.MonthPrepError
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.leadHabitOn
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Test

// Reflexión, protagonista y fechas marcadas (D-039) con la base en memoria.
class MonthV9RepositoryTest {

    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)
    private val dec2026 = YearMonth(2026, 12)
    private val jan2027 = YearMonth(2027, 1)

    /** Onboarding con «Entrenar», diario; devuelve su id. */
    private suspend fun setUp(): String {
        repos.profile.completeOnboarding(onboardingInput(birthDate = LocalDate(1995, 6, 15)))
        return repos.habit.observeHabits().first().single().habit.id
    }

    private suspend fun prep(month: YearMonth, reflection: MonthReflection? = null, lead: String? = null): MonthPrep {
        val item = repos.habit.observeHabits().first().single()
        return MonthPrep(
            month,
            mantra = null,
            goals = emptyList(),
            habits = listOf(MonthHabitChoice(item.habit.id, true, draftOf(item, dates.currentDate()))),
            reflection = reflection,
            lead = lead,
        )
    }

    private suspend fun plan(month: YearMonth) = repos.monthPlan.observePlans().first().firstOrNull { it.month == month }

    // ---- Reflexión ----

    @Test
    fun `LISTO del mes siguiente guarda la reflexion en el mes que se cierra y un reintento no escribe`() = runTest {
        setUp()
        dates.set(dec(26))
        val sent = prep(jan2027, MonthReflection(7, 5, 8))
        assertThat(repos.monthPlan.prepare(sent)).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(dec2026)?.reflection).isEqualTo(MonthReflection(7, 5, 8))
        assertThat(plan(jan2027)?.reflection).isNull()
        val before = db.monthPlans()

        assertThat(repos.monthPlan.prepare(sent)).isEqualTo(MonthPlanResult.Ok)
        assertThat(db.monthPlans()).isEqualTo(before)
        // El mismo formulario con otra reflexión ya no es un reintento.
        assertThat(repos.monthPlan.prepare(sent.copy(reflection = MonthReflection(7, 5, 9))))
            .isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.STALE)))
        assertThat(db.monthPlans()).isEqualTo(before)
    }

    @Test
    fun `SALTAR no escribe reflexion y conserva el mantra del mes en curso`() = runTest {
        setUp()
        repos.monthPlan.setMantra(dec2026, "Calma")
        dates.set(dec(26))
        assertThat(repos.monthPlan.prepare(prep(jan2027))).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(dec2026)?.reflection).isNull()
        assertThat(plan(dec2026)?.mantra).isEqualTo("Calma")
    }

    @Test
    fun `preparar el mes en curso no admite reflexion y sin ella prepara`() = runTest {
        setUp()
        dates.set(LocalDate(2027, 1, 3))
        assertThat(repos.monthPlan.prepare(prep(jan2027, MonthReflection(focus = 7))))
            .isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.REFLECTION_NOT_ALLOWED)))
        assertThat(db.monthPlans()).isEmpty()
        assertThat(repos.monthPlan.prepare(prep(jan2027))).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(dec2026)).isNull()
    }

    @Test
    fun `un valor fuera de 1 a 10 no escribe nada`() = runTest {
        setUp()
        dates.set(dec(26))
        assertThat(repos.monthPlan.prepare(prep(jan2027, MonthReflection(focus = 11))))
            .isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.REFLECTION_OUT_OF_RANGE)))
        assertThat(db.monthPlans()).isEmpty()
    }

    // ---- Protagonista ----

    @Test
    fun `el protagonista se elige y se quita en el mes en curso y no en otro`() = runTest {
        val train = setUp()
        assertThat(repos.monthPlan.setLead(dec2026, train)).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(dec2026)?.leadHabitId).isEqualTo(train)
        assertThat(repos.monthPlan.setLead(dec2026, null)).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(dec2026)?.leadHabitId).isNull()
        assertThat(repos.monthPlan.setLead(YearMonth(2026, 11), train)).isEqualTo(MonthPlanResult.NotEditable)
        assertThat(repos.monthPlan.setLead(dec2026, "h9")).isEqualTo(MonthPlanResult.Invalid(setOf(MonthPrepError.UNKNOWN_LEAD)))
    }

    @Test
    fun `preparar el mes siguiente no toca el protagonista del mes en curso`() = runTest {
        val train = setUp()
        repos.monthPlan.setLead(dec2026, train)
        dates.set(dec(26))
        assertThat(repos.monthPlan.prepare(prep(jan2027, MonthReflection(focus = 6)))).isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(dec2026)?.leadHabitId).isEqualTo(train)
        assertThat(plan(jan2027)?.leadHabitId).isNull()
        assertThat(repos.monthPlan.prepare(prep(jan2027).copy(openedPreparedAt = plan(jan2027)?.preparedAtMillis, lead = train)))
            .isEqualTo(MonthPlanResult.Ok)
        assertThat(plan(jan2027)?.leadHabitId).isEqualTo(train)
        assertThat(plan(dec2026)?.leadHabitId).isEqualTo(train)
    }

    @Test
    fun `archivar el protagonista lo deja vacio desde ese dia sin tocar el plan`() = runTest {
        val train = setUp()
        repos.monthPlan.setLead(dec2026, train)
        dates.set(dec(10))
        repos.habit.archive(train)
        val habits = repos.habit.observeHabits().first()
        val plans = repos.monthPlan.observePlans().first()
        assertThat(leadHabitOn(plans, habits, dec(9))).isEqualTo(train)
        assertThat(leadHabitOn(plans, habits, dec(10))).isNull()
        assertThat(plan(dec2026)?.leadHabitId).isEqualTo(train)
    }

    // ---- Fechas marcadas ----

    @Test
    fun `marcar, editar y borrar una fecha en VIDA`() = runTest {
        setUp()
        val march12 = LocalDate(2027, 3, 12)
        assertThat(repos.lifeMark.add(march12, "  Cumpleaños de mamá ")).isEqualTo(LifeMarkResult.Ok)
        val mark = repos.lifeMark.observeMarks().first().single()
        assertThat(mark.copy(id = "")).isEqualTo(LifeMark("", march12, "Cumpleaños de mamá"))

        assertThat(repos.lifeMark.update(mark.id, march12, "Cumple")).isEqualTo(LifeMarkResult.Ok)
        assertThat(repos.lifeMark.observeMarks().first().single().label).isEqualTo("Cumple")

        assertThat(repos.lifeMark.delete(mark.id)).isEqualTo(LifeMarkResult.Ok)
        assertThat(repos.lifeMark.observeMarks().first()).isEmpty()
        // Nunca DELETE: la fila queda con la etiqueta vacía.
        assertThat(db.lifeMarks().values.single().label).isEmpty()
        assertThat(repos.lifeMark.update(mark.id, march12, "Otra")).isEqualTo(LifeMarkResult.NotFound)
        assertThat(repos.lifeMark.delete(mark.id)).isEqualTo(LifeMarkResult.NotFound)
    }

    @Test
    fun `fuera del horizonte o con la etiqueta vacia no se marca`() = runTest {
        setUp()
        assertThat(
            repos.lifeMark.add(LocalDate(1900, 1, 1), "Antes"),
        ).isEqualTo(LifeMarkResult.Invalid(setOf(LifeMarkError.OUT_OF_HORIZON)))
        assertThat(repos.lifeMark.add(LocalDate(2027, 1, 1), "  ")).isEqualTo(LifeMarkResult.Invalid(setOf(LifeMarkError.EMPTY_LABEL)))
        assertThat(db.lifeMarks()).isEmpty()
    }

    @Test
    fun `como mucho 100 marcas y una borrada deja sitio`() = runTest {
        setUp()
        repeat(100) { assertThat(repos.lifeMark.add(LocalDate(2030, 1, 1), "Marca $it")).isEqualTo(LifeMarkResult.Ok) }
        assertThat(repos.lifeMark.add(LocalDate(2030, 1, 2), "Una más")).isEqualTo(LifeMarkResult.Invalid(setOf(LifeMarkError.TOO_MANY)))
        // Editar una de las 100 sí se puede.
        val first = repos.lifeMark.observeMarks().first().first()
        assertThat(repos.lifeMark.update(first.id, LocalDate(2030, 1, 3), "Editada")).isEqualTo(LifeMarkResult.Ok)
        repos.lifeMark.delete(first.id)
        assertThat(repos.lifeMark.add(LocalDate(2030, 1, 2), "Una más")).isEqualTo(LifeMarkResult.Ok)
    }

    @Test
    fun `sin perfil no hay marcas`() = runTest {
        assertThat(repos.lifeMark.add(LocalDate(2027, 1, 1), "Algo")).isEqualTo(LifeMarkResult.NoProfile)
        assertThat(repos.lifeMark.observeMarks().first()).isEmpty()
    }
}
