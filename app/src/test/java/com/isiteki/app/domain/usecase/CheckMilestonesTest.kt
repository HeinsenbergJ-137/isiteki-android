package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Test

// Hitos guardados y cola de celebraciones (D-034) con la base falsa. Perfil creado el lunes 30 de
// noviembre con «Entrenar» (Cuerpo, 30 min, diario).
class CheckMilestonesTest {
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(NOV30)
    private val repos = db.repositories(dates)
    private val settings = FakeSettings()
    private val check = CheckMilestones(repos.journal, repos.milestone, settings)

    private suspend fun train(): String {
        repos.profile.completeOnboarding(onboardingInput())
        return repos.habit.observeHabits().first().single().habit.id
    }

    /** Marca [habitId] cada día de [days] (cada uno es «hoy» al marcarlo) y deja hoy en el último. */
    private suspend fun markDays(habitId: String, from: LocalDate, days: Int) = repeat(days) {
        val day = from.plus(it, DateTimeUnit.DAY)
        dates.set(day)
        assertThat(repos.log.setDone(habitId, day, done = true)).isEqualTo(LogResult.Ok)
    }

    private suspend fun queueIds() = check.queue().first().map { it.id }

    @Test
    fun `la primera vez guarda lo ya alcanzado sin mostrarlo`() = runTest {
        val id = train()
        markDays(id, NOV30, 7)
        check()

        assertThat(db.milestones().values.map { it.id to it.celebrated }).containsExactly("STREAK|7" to true)
        assertThat(queueIds()).isEmpty()
        assertThat(settings.value.value.milestonesSeededFor).isEqualTo(db.profiles.value.keys.single())
    }

    @Test
    fun `un hito nuevo espera en la cola hasta celebrarlo y no se repite nunca`() = runTest {
        val id = train()
        markDays(id, NOV30, 6)
        check()
        assertThat(db.milestones()).isEmpty()

        markDays(id, dec(6), 1)
        check()
        assertThat(check.queue().first()).containsExactly(Milestone(MilestoneType.STREAK, 7, null, dec(6)))

        check.markCelebrated("STREAK|7")
        assertThat(queueIds()).isEmpty()
        // Desmarcar y volver a marcar no lo repite.
        repos.log.setDone(id, dec(6), done = false)
        check()
        repos.log.setDone(id, dec(6), done = true)
        check()
        assertThat(queueIds()).isEmpty()
        assertThat(check.observeAll().first().single().celebrated).isTrue()
    }

    @Test
    fun `desmarcar antes de verlo lo saca de la cola hasta volver a alcanzarlo`() = runTest {
        val id = train()
        markDays(id, NOV30, 6)
        check()
        markDays(id, dec(6), 1)
        check()

        repos.log.setDone(id, dec(6), done = false)
        check()
        assertThat(queueIds()).isEmpty()
        repos.log.setDone(id, dec(6), done = true)
        check()
        assertThat(queueIds()).containsExactly("STREAK|7")
    }

    @Test
    fun `un registro tardio de ayer que cruza el umbral tambien se celebra`() = runTest {
        val id = train()
        markDays(id, NOV30, 5)
        markDays(id, dec(6), 1) // el 5 queda abierto sin marcar: racha 6
        check()
        assertThat(queueIds()).isEmpty()

        assertThat(repos.log.setDone(id, dec(5), done = true)).isEqualTo(LogResult.Ok)
        check()
        assertThat(queueIds()).containsExactly("STREAK|7")
    }

    @Test
    fun `varios hitos a la vez salen en cola del mas grande al mas pequeno`() = runTest {
        val id = train()
        markDays(id, NOV30, 6) // racha 6 y Cuerpo 3 h
        check()
        repos.habit.create(HabitDraft("Ruta larga", Area.BODY, HabitType.ASPIRATIONAL, 240, EVERY_DAY))
        val long = repos.habit.observeHabits().first().first { it.habit.title == "Ruta larga" }.habit.id
        dates.set(dec(6))
        repos.log.setDone(long, dec(6), done = true) // racha 7 y Cuerpo 7 h (nivel 2)
        check()

        assertThat(queueIds()).containsExactly("STREAK|7", "AREA_LEVEL|2|BODY").inOrder()
    }

    @Test
    fun `otro perfil se siembra de nuevo y no se escribe para un perfil que ya no esta`() = runTest {
        val id = train()
        markDays(id, NOV30, 7)
        settings.value.value = LocalSettings(milestonesSeededFor = "perfil-anterior")
        check()
        assertThat(db.milestones().values.single().celebrated).isTrue()

        val stale = Milestone(MilestoneType.STREAK, 30, null, dec(6))
        assertThat(repos.milestone.record("perfil-anterior", listOf(stale))).isFalse()
        assertThat(db.milestones().keys).containsExactly("STREAK|7")
    }

    @Test
    fun `sin perfil no hay hitos ni cola`() = runTest {
        check()
        assertThat(db.milestones()).isEmpty()
        assertThat(settings.value.value.milestonesSeededFor).isNull()
        assertThat(queueIds()).isEmpty()
    }
}
