package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.local.SyncStatus
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.CustomHabitInput
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.isScheduled
import com.isiteki.app.domain.rules.logId
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.junit.Test

class RepositoryTest {

    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)

    private val input = OnboardingInput(
        name = "Neo",
        reviewTime = LocalTime(7, 30),
        mainHabit = CustomHabitInput("Entrenar", Area.HEALTH, HabitType.NON_NEGOTIABLE),
        templateKeys = setOf("time_3_priorities"),
    )

    /** Onboarding el día 1 y devuelve los ids de los hábitos (propio primero). */
    private suspend fun setUp(): List<String> {
        assertThat(repos.profile.completeOnboarding(input)).isInstanceOf(SetupResult.Ok::class.java)
        return repos.habit.observeHabits().first().map { it.habit.id }
    }

    // ---- Onboarding ----

    @Test
    fun `onboarding crea perfil, habitos y programacion en una transaccion`() = runTest {
        val ids = setUp()
        assertThat(db.profiles.value).hasSize(1)
        assertThat(ids).hasSize(2)
        assertThat(db.schedules.value).hasSize(2)
        val profile = repos.profile.observeProfile().first()!!
        assertThat(profile.startDate).isEqualTo(dec(1))
        assertThat(profile.reviewTime).isEqualTo(LocalTime(7, 30))
        // Columnas de sync listas para la Fase 3.
        val habit = db.habits.value.values.first()
        assertThat(habit.sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        assertThat(habit.sync.serverRevision).isNull()
        assertThat(java.util.UUID.fromString(habit.id).version()).isEqualTo(4)
    }

    @Test
    fun `onboarding repetido o invalido no escribe nada`() = runTest {
        val invalid = repos.profile.completeOnboarding(input.copy(name = ""))
        assertThat(invalid).isEqualTo(SetupResult.Invalid(setOf(OnboardingError.NAME_EMPTY)))
        assertThat(db.profiles.value).isEmpty()

        setUp()
        assertThat(repos.profile.completeOnboarding(input)).isEqualTo(SetupResult.AlreadySetUp)
        assertThat(db.profiles.value).hasSize(1)
        assertThat(db.habits.value).hasSize(2)
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `observeHabits nunca emite un habito sin su programacion`() = runTest {
        val emissions = mutableListOf<List<HabitWithSchedules>>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { repos.habit.observeHabits().toList(emissions) }
        setUp()
        job.cancel()
        assertThat(emissions.first()).isEmpty()
        assertThat(emissions.last()).hasSize(2)
        assertThat(emissions.flatten().all { it.schedules.isNotEmpty() }).isTrue()
    }

    @Test
    fun `journal reune dia, perfil, habitos, registros y revisiones`() = runTest {
        assertThat(repos.journal.observe().first().profile).isNull()
        val (own) = setUp()
        repos.log.setDone(own, dec(1), true)
        val journal = repos.journal.observe().first()
        assertThat(journal.today).isEqualTo(dec(1))
        assertThat(journal.profile?.name).isEqualTo("Neo")
        assertThat(journal.habits.map { it.habit.id }).contains(own)
        assertThat(journal.logs.map { it.habitId }).containsExactly(own)
        assertThat(journal.reviews).isEmpty()
    }

    // ---- Registro en Hoy ----

    @Test
    fun `marcar, desmarcar y volver a marcar reutiliza la misma fila`() = runTest {
        val (h) = setUp()
        repeat(2) { assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Ok) } // doble toque
        assertThat(db.logs.value).hasSize(1)
        assertThat(repos.log.setDone(h, dec(1), done = false)).isEqualTo(LogResult.Ok)
        assertThat(db.activeLogs()).isEmpty()
        assertThat(db.logs.value.values.single().sync.isDeleted).isTrue() // tombstone, no DELETE
        repos.log.setDone(h, dec(1), done = true)
        assertThat(db.logs.value.keys).containsExactly(logId(h, dec(1)))
        assertThat(repos.log.observeLogs().first().sumOf { it.xpAwarded }).isEqualTo(20)
    }

    @Test
    fun `fuera de la revision solo se escribe hoy - D-014`() = runTest {
        val (h) = setUp()
        assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Ok)
        dates.set(dec(2))
        // Toque fijado el día 1 a las 23:59:59 y escrito el día 2: se rechaza y no escribe nada.
        assertThat(repos.log.setDone(h, dec(1), done = false)).isEqualTo(LogResult.Rejected(LogCheck.NOT_TODAY))
        assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Rejected(LogCheck.NOT_TODAY))
        assertThat(db.activeLogs().map { it.localDate }).containsExactly(dec(1))
        // Ni el futuro ni días ya fuera de la ventana.
        assertThat(repos.log.setDone(h, dec(3), done = true)).isEqualTo(LogResult.Rejected(LogCheck.NOT_TODAY))
        dates.set(dec(3))
        assertThat(repos.log.setDone(h, dec(1), done = false)).isEqualTo(LogResult.Rejected(LogCheck.NOT_TODAY))
        assertThat(db.logs.value).hasSize(1)
        // Hoy sí.
        assertThat(repos.log.setDone(h, dec(3), done = true)).isEqualTo(LogResult.Ok)
    }

    @Test
    fun `si la medianoche cae a mitad de la escritura se deshace todo - D-014`() = runTest {
        val (h) = setUp()
        // Marcar: la comprobación ve el día 1, pero al terminar de escribir ya es el día 2.
        dates.advanceAfterReads(1, dec(2))
        assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Rejected(LogCheck.NOT_TODAY))
        assertThat(db.logs.value).isEmpty()

        // Desmarcar: lo mismo, y la marca previa sigue intacta.
        dates.set(dec(3))
        assertThat(repos.log.setDone(h, dec(3), done = true)).isEqualTo(LogResult.Ok)
        dates.advanceAfterReads(1, dec(4))
        assertThat(repos.log.setDone(h, dec(3), done = false)).isEqualTo(LogResult.Rejected(LogCheck.NOT_TODAY))
        assertThat(db.activeLogs().map { it.localDate }).containsExactly(dec(3))
    }

    @Test
    fun `la revision sigue siendo la via para escribir en ayer`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        // El toque de las 23:59:59 que acabó pasada la medianoche se pierde en Hoy...
        assertThat(repos.log.setDone(own, dec(1), done = true)).isEqualTo(LogResult.Rejected(LogCheck.NOT_TODAY))
        assertThat(db.activeLogs()).isEmpty()
        // ...y se recupera en la revisión, que no depende de setDone.
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(own), null, null))).isEqualTo(ReviewResult.Ok)
        with(db.activeLogs().single()) {
            assertThat(localDate).isEqualTo(dec(1))
            assertThat(loggedFromReview).isTrue()
            assertThat(xpAwarded).isEqualTo(20)
        }
    }

    @Test
    fun `tras confirmar la revision ayer queda cerrado`() = runTest {
        val (h) = setUp()
        dates.set(dec(2))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), emptySet(), null, null))).isEqualTo(ReviewResult.Ok)
        // Ni Hoy (solo hoy, D-014) ni una segunda revisión pueden escribir ya en el día 1.
        assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Rejected(LogCheck.NOT_TODAY))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(h), null, null)))
            .isEqualTo(ReviewResult.Rejected(ReviewAvailability.ALREADY_DONE))
        assertThat(db.activeLogs()).isEmpty()
    }

    // ---- Revisión matutina atómica ----

    @Test
    fun `confirmar aplica correcciones, sueno y momento juntos`() = runTest {
        val (own, template) = setUp()
        repos.log.setDone(own, dec(1), done = true)
        dates.set(dec(2))

        val result = repos.review.confirm(
            ReviewDraft(
                target = dec(1),
                initiallyDoneHabitIds = setOf(own),
                doneHabitIds = setOf(template),
                sleepHours = 7.3f,
                memorableMoment = " Concierto\n en vivo ",
            ),
        )

        assertThat(result).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs().map { it.habitId }).containsExactly(template)
        assertThat(db.activeLogs().single().loggedFromReview).isTrue()
        val review = repos.review.observeReviews().first().single()
        assertThat(review.reviewedDate).isEqualTo(dec(1))
        assertThat(review.sleepHours).isEqualTo(7.5f)
        assertThat(review.memorableMoment).isEqualTo("Concierto en vivo")
        assertThat(db.transactions).isGreaterThan(0)
    }

    @Test
    fun `revision abierta el lunes y guardada el martes expira sin escribir nada`() = runTest {
        val (own) = setUp()
        dates.set(dec(7)) // lunes: se abre la revisión del domingo 6
        val draft =
            ReviewDraft(
                target = dec(6),
                initiallyDoneHabitIds = emptySet(),
                doneHabitIds = setOf(own),
                sleepHours = 8f,
                memorableMoment = "x",
            )
        dates.set(dec(8)) // la pantalla se queda abierta hasta el martes

        assertThat(repos.review.confirm(draft)).isEqualTo(ReviewResult.Rejected(ReviewAvailability.EXPIRED))
        assertThat(db.logs.value).isEmpty()
        assertThat(db.reviews.value).isEmpty()
    }

    @Test
    fun `un fallo a mitad de la confirmacion deshace las correcciones`() = runTest {
        val (own, template) = setUp()
        repos.log.setDone(own, dec(1), done = true)
        dates.set(dec(2))
        val before = db.logs.value
        db.failNextReviewWrite = true

        val error = runCatching {
            repos.review.confirm(ReviewDraft(dec(1), setOf(own), setOf(template), 6f, "y"))
        }.exceptionOrNull()

        assertThat(error).isNotNull()
        assertThat(db.logs.value).isEqualTo(before) // ni el alta de `template` ni la baja de `own`
        assertThat(db.reviews.value).isEmpty()
        // Reintento: ahora sí entra todo.
        assertThat(repos.review.confirm(ReviewDraft(dec(1), setOf(own), setOf(template), 6f, "y"))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs().map { it.habitId }).containsExactly(template)
    }

    @Test
    fun `confirmar dos veces la misma revision`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(own), null, null))).isEqualTo(ReviewResult.Ok)
        assertThat(repos.review.confirm(ReviewDraft(dec(1), setOf(own), emptySet(), null, null)))
            .isEqualTo(ReviewResult.Rejected(ReviewAvailability.ALREADY_DONE))
        assertThat(db.activeLogs()).hasSize(1) // la segunda no desmarcó nada
    }

    @Test
    fun `no hay revision del dia anterior al alta`() = runTest {
        setUp()
        assertThat(repos.review.confirm(ReviewDraft(NOV30, emptySet(), emptySet(), null, null)))
            .isEqualTo(ReviewResult.Rejected(ReviewAvailability.NOT_APPLICABLE))
    }

    @Test
    fun `la revision ignora habitos no programados ayer`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        val result = repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(own, "inventado"), null, null))
        assertThat(result).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs().map { it.habitId }).containsExactly(own)
    }

    @Test
    fun `una marca que el usuario no vio al abrir la revision no se borra`() = runTest {
        val (own) = setUp()
        // Marca del día 1 que no está en lo que vio el usuario (p. ej., llegó por otra vía tras abrir
        // el formulario; desde D-014 un toque tardío de Hoy ya no puede escribir en ayer).
        assertThat(repos.log.setDone(own, dec(1), done = true)).isEqualTo(LogResult.Ok)
        dates.set(dec(2))
        val seen = emptySet<String>()
        // Confirma solo el sueño, sin tocar hábitos.
        assertThat(repos.review.confirm(ReviewDraft(dec(1), seen, seen, 7f, null))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs().map { it.habitId }).containsExactly(own)
    }

    @Test
    fun `la revision puede retirar el registro de un habito archivado ese mismo dia`() = runTest {
        val (own) = setUp()
        repos.log.setDone(own, dec(1), done = true)
        repos.habit.archive(own) // archivado el mismo día 1
        dates.set(dec(2))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), setOf(own), emptySet(), null, null))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs()).isEmpty()
        assertThat(repos.log.observeLogs().first().sumOf { it.xpAwarded }).isEqualTo(0)
    }

    @Test
    fun `volver atras de zona horaria no reabre un dia ya revisado`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        repos.review.confirm(ReviewDraft(dec(1), emptySet(), emptySet(), null, null))
        dates.set(dec(1)) // el reloj vuelve al día 1 por un cambio de zona
        assertThat(repos.log.setDone(own, dec(1), done = true))
            .isEqualTo(LogResult.Rejected(LogCheck.DAY_CLOSED_BY_REVIEW))
    }

    // ---- Programación versionada ----

    @Test
    fun `archivar hoy y registrar ayer desde la revision`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        assertThat(repos.habit.archive(own)).isEqualTo(HabitWriteResult.Ok)
        assertThat(repos.log.setDone(own, dec(2), done = true)).isEqualTo(LogResult.Rejected(LogCheck.NOT_SCHEDULED))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(own), null, null))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs().single().localDate).isEqualTo(dec(1))
        assertThat(repos.habit.archive(own)).isEqualTo(HabitWriteResult.AlreadyArchived)
    }

    @Test
    fun `archivar el mismo dia del alta conserva el registro y la revision puede retirarlo`() = runTest {
        val (own) = setUp() // alta el día 1
        assertThat(repos.log.setDone(own, dec(1), done = true)).isEqualTo(LogResult.Ok)
        assertThat(repos.habit.archive(own)).isEqualTo(HabitWriteResult.Ok)

        val item = repos.habit.observeHabits().first().first { it.habit.id == own }
        assertThat(item.habit.archivedOn).isEqualTo(dec(1))
        assertThat(isScheduled(item, dec(1))).isFalse()
        assertThat(item.schedules).hasSize(1) // archivar no toca la programación
        // El pasado no se reescribe: el registro y su XP siguen; desde Hoy ya no se puede desmarcar.
        assertThat(db.activeLogs().single().xpAwarded).isEqualTo(20)
        assertThat(repos.log.setDone(own, dec(1), done = false)).isEqualTo(LogResult.Rejected(LogCheck.NOT_SCHEDULED))
        assertThat(db.activeLogs()).hasSize(1)

        // Al día siguiente la revisión lo muestra y lo puede retirar (D-010, punto 5).
        dates.set(dec(2))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), setOf(own), emptySet(), null, null))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs()).isEmpty()
        assertThat(db.logs.value.values.single().sync.isDeleted).isTrue()
    }

    @Test
    fun `archivar o reprogramar nunca afecta a un dia ya cerrado por la revision`() = runTest {
        val (own, other) = setUp() // alta el día 1
        dates.set(dec(3))
        assertThat(repos.review.confirm(ReviewDraft(dec(2), emptySet(), emptySet(), null, null))).isEqualTo(ReviewResult.Ok)
        // Un cambio de zona horaria devuelve el reloj al día 2, ya cerrado.
        dates.set(dec(2))

        assertThat(repos.habit.archive(own)).isEqualTo(HabitWriteResult.Ok)
        assertThat(repos.habit.reschedule(other, setOf(DayOfWeek.MONDAY))).isEqualTo(HabitWriteResult.Ok)

        val items = repos.habit.observeHabits().first().associateBy { it.habit.id }
        assertThat(items.getValue(own).habit.archivedOn).isEqualTo(dec(3))
        assertThat(items.getValue(other).schedules.maxOf { it.effectiveFrom }).isEqualTo(dec(3))
        // El día 2 (miércoles) sigue programado para los dos, como cuando se confirmó.
        assertThat(isScheduled(items.getValue(own), dec(2))).isTrue()
        assertThat(isScheduled(items.getValue(other), dec(2))).isTrue()
    }

    @Test
    fun `reprogramar no cambia el pasado y una sola version por dia`() = runTest {
        val (own) = setUp()
        dates.set(dec(7)) // lunes
        repos.habit.reschedule(own, setOf(DayOfWeek.MONDAY))
        repos.habit.reschedule(own, setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY))
        val item = repos.habit.observeHabits().first().first { it.habit.id == own }

        assertThat(item.schedules).hasSize(2)
        assertThat(isScheduled(item, dec(5))).isTrue() // sábado anterior: versión diaria
        assertThat(isScheduled(item, dec(12))).isFalse() // sábado siguiente: versión nueva
        assertThat(isScheduled(item, dec(8))).isTrue()
        assertThat(repos.habit.reschedule(own, emptySet())).isEqualTo(HabitWriteResult.Invalid)
    }

    @Test
    fun `el progreso se recalcula al desmarcar el ultimo habito del dia`() = runTest {
        val (own) = setUp()
        repos.log.setDone(own, dec(1), done = true)
        suspend fun streak() = computeProgress(
            repos.habit.observeHabits().first(),
            repos.log.observeLogs().first(),
            repos.review.observeReviews().first(),
            dates.currentDate(),
        ).streak.current
        assertThat(streak()).isEqualTo(1)
        repos.log.setDone(own, dec(1), done = false)
        assertThat(streak()).isEqualTo(0)
    }
}
