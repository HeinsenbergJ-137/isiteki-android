package com.isiteki.app.debugtools

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.MonthReflection
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.usecase.CheckMilestones
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import org.junit.Test

// Cargar un escenario siembra los hitos con su propio hoy, en la misma transacción (D-034; corrección
// de Codex, segunda pasada de la Fase 8). Con la base falsa en lugar de Room.
class ScenarioWriterTest {

    private val tuesday = LocalDate(2026, 12, 8)
    private val db = FakeDatabase()

    /** El reloj aún va 3 días por detrás: la fecha simulada se publica después de cargar. */
    private val dates = FakeDateProvider(tuesday.minus(3, DateTimeUnit.DAY))
    private val repos = db.repositories(dates)
    private val check = CheckMilestones(repos.journal, repos.milestone)

    private fun daos() = ScenarioDaos(
        db.profileDao, db.habitDao, db.scheduleDao, db.logDao, db.reviewDao, db.planDao, db.dayNoteDao, db.monthPlanDao,
        db.ledger(dates), db.lifeMarkDao,
    )

    @Test
    fun `a punto de subir cargado desde otra fecha no celebra lo que trae y si el siguiente registro`() = runTest {
        val data = Scenarios.byId(Scenarios.ABOUT_TO_LEVEL_UP).build(tuesday)
        db.tx.inTransaction { insertScenario(daos(), data) }
        assertThat(db.milestoneSeeds()).hasSize(1)
        val seeded = db.milestones().values
        assertThat(seeded.all { it.celebrated }).isTrue()

        // El observador corre antes de que cambie la fecha simulada y después.
        check()
        dates.set(data.today)
        check()
        assertThat(check.queue().first()).isEmpty()
        assertThat(db.milestones().values).containsExactlyElementsIn(seeded)

        val train = data.habits.first { it.habit.area == Area.BODY }.habit.id
        assertThat(repos.log.setDone(train, data.today, done = true)).isEqualTo(LogResult.Ok)
        assertThat(check.queue().first().map { it.id }).containsExactly("STREAK|7", "AREA_LEVEL|2|BODY").inOrder()
    }

    @Test
    fun `un escenario vacio no siembra nada`() = runTest {
        db.tx.inTransaction { insertScenario(daos(), Scenarios.byId(Scenarios.EMPTY).build(tuesday)) }
        assertThat(db.milestoneSeeds()).isEmpty()
        assertThat(db.milestones()).isEmpty()
    }

    @Test
    fun `rangos y marcas escribe las marcas, la reflexion y el protagonista sin celebrar nada al cargar`() = runTest {
        val data = Scenarios.byId(Scenarios.RANKS_AND_MARKS).build(tuesday)
        db.tx.inTransaction { insertScenario(daos(), data) }
        dates.set(data.today)
        check()
        assertThat(check.queue().first()).isEmpty()
        assertThat(repos.lifeMark.observeMarks().first().map { it.label })
            .containsExactly("Primer día de universidad", "Cumpleaños de mamá", "Viaje").inOrder()
        val plans = repos.monthPlan.observePlans().first()
        assertThat(plans.single { it.month == YearMonth(2026, 11) }.reflection).isEqualTo(MonthReflection(7, 5, 8))
        assertThat(plans.single { it.month == YearMonth(2026, 12) }.leadHabitId).isEqualTo(data.habits[1].habit.id)
    }
}
