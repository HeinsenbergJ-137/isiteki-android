package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.DayNoteResult
import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.logId
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Test

// Hitos guardados y cola de celebraciones (D-034) con la base falsa. Perfil creado el lunes 30 de
// noviembre con «Entrenar» (Cuerpo, 30 min, diario). Cada registro evalúa los hitos en su transacción.
@OptIn(ExperimentalCoroutinesApi::class)
class CheckMilestonesTest {
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(NOV30)
    private val repos = db.repositories(dates)
    private val check = CheckMilestones(repos.journal, repos.milestone)

    private suspend fun train(): String {
        repos.profile.completeOnboarding(onboardingInput())
        return repos.habit.observeHabits().first().single().habit.id
    }

    private suspend fun create(title: String, minutes: Int): String {
        repos.habit.create(HabitDraft(title, Area.BODY, HabitType.ASPIRATIONAL, minutes, EVERY_DAY))
        return repos.habit.observeHabits().first().first { it.habit.title == title }.habit.id
    }

    /** Marca [habitId] cada día de [days] (cada uno es «hoy» al marcarlo) y deja hoy en el último. */
    private suspend fun markDays(habitId: String, from: LocalDate, days: Int) = repeat(days) {
        val day = from.plus(it, DateTimeUnit.DAY)
        dates.set(day)
        assertThat(repos.log.setDone(habitId, day, done = true)).isEqualTo(LogResult.Ok)
    }

    private suspend fun queueIds() = check.queue().first().map { it.id }

    private fun profileId() = db.profiles.value.keys.single()

    @Test
    fun `la primera vez guarda lo ya alcanzado sin mostrarlo`() = runTest {
        val id = train()
        markDays(id, NOV30, 7)
        db.forgetMilestones() // datos que llegan de la v7
        check()

        assertThat(db.milestones().values.map { it.id to it.celebrated }).containsExactly("STREAK|7" to true)
        assertThat(queueIds()).isEmpty()
        assertThat(db.milestoneSeeds()).containsExactly(profileId())
    }

    @Test
    fun `un hito nuevo espera en la cola hasta celebrarlo y no se repite nunca`() = runTest {
        val id = train()
        markDays(id, NOV30, 6)
        assertThat(db.milestones()).isEmpty()

        markDays(id, dec(6), 1) // sin llamar a check: lo guarda el propio registro
        assertThat(check.queue().first()).containsExactly(Milestone(MilestoneType.STREAK, 7, null, dec(6)))

        check.markCelebrated("STREAK|7")
        assertThat(queueIds()).isEmpty()
        // Desmarcar y volver a marcar no lo repite.
        repos.log.setDone(id, dec(6), done = false)
        repos.log.setDone(id, dec(6), done = true)
        check()
        assertThat(queueIds()).isEmpty()
        assertThat(check.observeAll().first().single().celebrated).isTrue()
    }

    @Test
    fun `desmarcar antes de verlo lo saca de la cola hasta volver a alcanzarlo`() = runTest {
        val id = train()
        markDays(id, NOV30, 7)

        repos.log.setDone(id, dec(6), done = false)
        assertThat(queueIds()).isEmpty()
        repos.log.setDone(id, dec(6), done = true)
        assertThat(queueIds()).containsExactly("STREAK|7")
    }

    @Test
    fun `un registro tardio de ayer que cruza el umbral tambien se celebra`() = runTest {
        val id = train()
        markDays(id, NOV30, 5)
        markDays(id, dec(6), 1) // el 5 queda abierto sin marcar: racha 6
        assertThat(queueIds()).isEmpty()

        assertThat(repos.log.setDone(id, dec(5), done = true)).isEqualTo(LogResult.Ok)
        assertThat(queueIds()).containsExactly("STREAK|7")
    }

    @Test
    fun `varios hitos a la vez salen en cola del mas grande al mas pequeno`() = runTest {
        val id = train()
        markDays(id, NOV30, 6) // racha 6 y Cuerpo 3 h
        val long = create("Ruta larga", 240)
        dates.set(dec(6))
        repos.log.setDone(long, dec(6), done = true) // racha 7 y Cuerpo 7 h (nivel 2)

        assertThat(queueIds()).containsExactly("STREAK|7", "AREA_LEVEL|2|BODY").inOrder()
    }

    @Test
    fun `al cambiar de perfil la siembra usa solo los datos del perfil nuevo`() = runTest {
        val id = train()
        markDays(id, NOV30, 7) // perfil A: racha 7
        // Un escenario sustituye el perfil en una transacción: B con el mismo hábito y solo 6 días.
        val a = db.profiles.value.values.single()
        db.tx.inTransaction {
            db.profiles.value = mapOf("B" to a.copy(id = "B"))
            db.logs.value = db.logs.value.filterValues { it.localDate < dec(6) }
            db.forgetMilestones()
        }
        check()
        assertThat(db.milestoneSeeds()).containsExactly("B")
        assertThat(db.milestones()).isEmpty()

        // El séptimo día real de B sí se celebra.
        markDays(id, dec(6), 1)
        assertThat(queueIds()).containsExactly("STREAK|7")
    }

    @Test
    fun `la siembra va antes del primer HECHO de un aviso y es atomica`() = runTest {
        val id = train()
        markDays(id, NOV30, 6) // racha 6
        db.forgetMilestones() // datos de la v7: aún sin sembrar
        dates.set(dec(6))
        // Una revisión que falla a mitad no deja ni hitos ni marca de siembra.
        db.failNextReviewWrite = true
        val draft = ReviewDraft(dec(5), setOf(id), setOf(id), sleepHours = null, bestOfDay = null, mood = 3)
        assertThat(runCatching { repos.review.confirm(draft) }.isFailure).isTrue()
        assertThat(db.milestoneSeeds()).isEmpty()
        assertThat(db.milestones()).isEmpty()

        // HECHO desde la notificación sin abrir la app: siembra (racha 6, nada) y después registra el 7.
        assertThat(repos.log.markDone(id, dec(6))).isEqualTo(DoneResult.Created(30))
        assertThat(db.milestoneSeeds()).containsExactly(profileId())
        assertThat(queueIds()).containsExactly("STREAK|7")
    }

    @Test
    fun `dos niveles cruzados por dos registros distintos se celebran los dos`() = runTest {
        train()
        val long = create("Ruta larga", 240)
        markDays(long, NOV30, 2) // 8 h: nivel 2 de Cuerpo (5 h)
        markDays(long, dec(2), 2) // 16 h: nivel 3 (15 h), sin haber visto el 2 ni comprobado entre medias

        assertThat(queueIds()).containsExactly("AREA_LEVEL|3|BODY", "AREA_LEVEL|2|BODY").inOrder()
    }

    /**
     * Base con registros de fecha futura (un retroceso del reloj, D-011): «Ruta larga» (Cuerpo, 4 h) el
     * 30 y, aún sin contar, el 1, el 2 y el 3. Hoy es el 30 y ya está sembrado.
     */
    private suspend fun futureLogs(): Pair<String, String> {
        val entrenar = train()
        val long = create("Ruta larga", 240)
        markDays(long, NOV30, 1)
        val row = db.activeLogs().single()
        (1..3).forEach { db.logs.value += logId(long, dec(it)) to row.copy(id = logId(long, dec(it)), localDate = dec(it)) }
        assertThat(db.milestones()).isEmpty()
        return entrenar to long
    }

    @Test
    fun `registros futuros que pasan a contar celebran los dos niveles que cruzaron`() = runTest {
        futureLogs()
        dates.set(dec(4)) // al abrir la app: 8 h el 1 (nivel 2) y 16 h el 3 (nivel 3)
        check()
        assertThat(queueIds()).containsExactly("AREA_LEVEL|3|BODY", "AREA_LEVEL|2|BODY").inOrder()
    }

    @Test
    fun `un registro que descubre registros futuros ya contados conserva los dos niveles`() = runTest {
        val (entrenar) = futureLogs()
        dates.set(dec(4)) // sin abrir la app: el HECHO de un aviso los descubre antes de escribir
        assertThat(repos.log.markDone(entrenar, dec(4))).isEqualTo(DoneResult.Created(30))
        assertThat(queueIds()).containsExactly("AREA_LEVEL|3|BODY", "AREA_LEVEL|2|BODY").inOrder()
    }

    @Test
    fun `un registro tardio adelanta el primer dia de un hito ya guardado sin repetirlo`() = runTest {
        train()
        val big = create("Ruta larga", 240)
        val small = create("Paseo", 60)
        markDays(big, dec(1), 1) // 4 h el 1
        markDays(small, dec(2), 1) // 5 h el 2: nivel 2 de Cuerpo con fecha del 2
        assertThat(db.milestones().getValue("AREA_LEVEL|2|BODY").achievedOn).isEqualTo(dec(2))
        check.markCelebrated("AREA_LEVEL|2|BODY")

        assertThat(repos.log.setDone(small, dec(1), done = true)).isEqualTo(LogResult.Ok) // AYER: 5 h ya el 1
        val row = db.milestones().getValue("AREA_LEVEL|2|BODY")
        assertThat(row.achievedOn).isEqualTo(dec(1))
        assertThat(row.celebrated).isTrue()
        assertThat(queueIds()).isEmpty()
    }

    @Test
    fun `editar lo mejor del dia no vuelve a evaluar los hitos`() = runTest {
        val id = train()
        val seen = mutableListOf<Journal>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { check.inputs().toList(seen) }
        val start = seen.size

        assertThat(repos.dayNote.setBestOfDay(NOV30, "Buen entreno")).isEqualTo(DayNoteResult.Ok)
        assertThat(seen).hasSize(start)
        repos.log.setDone(id, NOV30, done = true)
        assertThat(seen).hasSize(start + 1)
        dates.set(dec(1))
        assertThat(seen).hasSize(start + 2)
    }

    @Test
    fun `sin perfil no hay hitos ni cola`() = runTest {
        check()
        assertThat(db.milestones()).isEmpty()
        assertThat(db.milestoneSeeds()).isEmpty()
        assertThat(queueIds()).isEmpty()
    }
}
