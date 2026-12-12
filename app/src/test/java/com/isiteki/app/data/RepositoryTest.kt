package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.isiteki.app.data.local.SyncStatus
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.ProfileWriteResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitTemplates
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingHabit
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.isScheduled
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
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Test

class RepositoryTest {

    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(1))
    private val repos = db.repositories(dates)

    private val input = onboardingInput().let { base ->
        base.copy(habits = base.habits + OnboardingHabit(HabitTemplates.first().toDraft(), HabitTemplates.first().key))
    }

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
    fun `el alta valida el nacimiento y fija el inicio con la misma lectura del dia (Codex F4-9)`() = runTest {
        // Nacido «hoy» (día 1) y el reloj vuelve al 30-11 justo después de la primera lectura.
        dates.advanceAfterReads(1, LocalDate(2026, 11, 30))
        assertThat(repos.profile.completeOnboarding(input.copy(birthDate = dec(1)))).isInstanceOf(SetupResult.Ok::class.java)
        val profile = repos.profile.observeProfile().first()!!
        assertThat(profile.startDate).isEqualTo(dec(1))
        assertThat(profile.startDate).isAtLeast(profile.birthDate!!)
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
        assertThat(repos.log.observeLogs().first().sumOf { it.minutes }).isEqualTo(30)
    }

    @Test
    fun `desde Hoy se escribe hoy y ayer abierto - D-016`() = runTest {
        val (h) = setUp()
        assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Ok)
        dates.set(dec(2))
        // Ayer sigue abierto: se desmarca y se vuelve a marcar.
        assertThat(repos.log.setDone(h, dec(1), done = false)).isEqualTo(LogResult.Ok)
        assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Ok)
        // Ni el futuro ni días ya fuera de la ventana.
        assertThat(repos.log.setDone(h, dec(3), done = true)).isEqualTo(LogResult.Rejected(LogCheck.FUTURE))
        dates.set(dec(3))
        assertThat(repos.log.setDone(h, dec(1), done = false)).isEqualTo(LogResult.Rejected(LogCheck.OUT_OF_WINDOW))
        assertThat(db.activeLogs().map { it.localDate }).containsExactly(dec(1))
        assertThat(repos.log.setDone(h, dec(3), done = true)).isEqualTo(LogResult.Ok)
    }

    @Test
    fun `si la ventana de ayer se cierra a mitad de la escritura se deshace todo`() = runTest {
        val (h) = setUp()
        dates.set(dec(2))
        // Corrección del día 1 comprobada el día 2 a las 23:59:59 y terminada el día 3.
        dates.advanceAfterReads(1, dec(3))
        assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Rejected(LogCheck.OUT_OF_WINDOW))
        assertThat(db.logs.value).isEmpty()

        // Un toque de hoy que termina mañana sí vale: hoy pasa a ser ayer, aún abierto.
        dates.set(dec(3))
        dates.advanceAfterReads(1, dec(4))
        assertThat(repos.log.setDone(h, dec(3), done = true)).isEqualTo(LogResult.Ok)
    }

    @Test
    fun `un habito creado con el reloj en un dia ya revisado empieza al dia siguiente`() = runTest {
        setUp()
        dates.set(dec(3))
        assertThat(repos.review.confirm(ReviewDraft(dec(2), emptySet(), emptySet(), null, null, mood = 3))).isEqualTo(ReviewResult.Ok)
        dates.set(dec(2)) // cambio de zona horaria
        val draft = com.isiteki.app.domain.rules.NEW_HABIT_DEFAULTS.copy(name = "Leer")
        assertThat(repos.habit.create(draft)).isEqualTo(HabitWriteResult.Ok)
        val created = repos.habit.observeHabits().first().single { it.habit.title == "Leer" }
        assertThat(created.habit.createdOn).isEqualTo(dec(3))
        assertThat(isScheduled(created, dec(2))).isFalse()
    }

    @Test
    fun `el toque de las 23 59 59 escrito pasada la medianoche se guarda en su dia`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        assertThat(repos.log.setDone(own, dec(1), done = true)).isEqualTo(LogResult.Ok)
        with(db.activeLogs().single()) {
            assertThat(localDate).isEqualTo(dec(1))
            assertThat(loggedFromReview).isFalse()
            assertThat(minutes).isEqualTo(30)
        }
    }

    @Test
    fun `tras confirmar la revision ayer queda cerrado`() = runTest {
        val (h) = setUp()
        dates.set(dec(2))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), emptySet(), null, null, mood = 3))).isEqualTo(ReviewResult.Ok)
        // Ni Hoy ni una segunda revisión pueden escribir ya en el día 1.
        assertThat(repos.log.setDone(h, dec(1), done = true)).isEqualTo(LogResult.Rejected(LogCheck.DAY_CLOSED_BY_REVIEW))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(h), null, null, mood = 3)))
            .isEqualTo(ReviewResult.Rejected(ReviewAvailability.ALREADY_DONE))
        assertThat(db.activeLogs()).isEmpty()
    }

    // ---- Revisión matutina atómica ----

    @Test
    fun `sin animo la revision no se confirma ni escribe nada`() = runTest {
        val (h) = setUp()
        dates.set(dec(2))
        listOf(null, 0, 6).forEach { mood ->
            assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(h), 7f, "x", mood = mood)))
                .isEqualTo(ReviewResult.MissingMood)
        }
        assertThat(db.activeLogs()).isEmpty()
        assertThat(db.reviews.value).isEmpty()
        assertThat(repos.dayNote.observeNotes().first()).isEmpty()
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(h), 7f, "x", mood = 5))).isEqualTo(ReviewResult.Ok)
        assertThat(repos.review.observeReviews().first().single().mood).isEqualTo(5)
    }

    @Test
    fun `confirmar aplica correcciones, sueno y lo mejor del dia juntos`() = runTest {
        val (own, template) = setUp()
        repos.log.setDone(own, dec(1), done = true)
        dates.set(dec(2))

        val result = repos.review.confirm(
            ReviewDraft(
                target = dec(1),
                initiallyDoneHabitIds = setOf(own),
                doneHabitIds = setOf(template),
                sleepHours = 7.3f,
                bestOfDay = " Concierto\n en vivo ",
                mood = 3,
            ),
        )

        assertThat(result).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs().map { it.habitId }).containsExactly(template)
        assertThat(db.activeLogs().single().loggedFromReview).isTrue()
        val review = repos.review.observeReviews().first().single()
        assertThat(review.reviewedDate).isEqualTo(dec(1))
        assertThat(review.sleepHours).isEqualTo(7.5f)
        assertThat(repos.dayNote.observeNotes().first().single()).isEqualTo(DayNote(dec(1), "Concierto en vivo"))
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
                bestOfDay = "x",
                mood = 3,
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
            repos.review.confirm(ReviewDraft(dec(1), setOf(own), setOf(template), 6f, "y", mood = 3))
        }.exceptionOrNull()

        assertThat(error).isNotNull()
        assertThat(db.logs.value).isEqualTo(before) // ni el alta de `template` ni la baja de `own`
        assertThat(db.reviews.value).isEmpty()
        // Reintento: ahora sí entra todo.
        assertThat(repos.review.confirm(ReviewDraft(dec(1), setOf(own), setOf(template), 6f, "y", mood = 3))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs().map { it.habitId }).containsExactly(template)
    }

    @Test
    fun `confirmar dos veces la misma revision`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(own), null, null, mood = 3))).isEqualTo(ReviewResult.Ok)
        assertThat(repos.review.confirm(ReviewDraft(dec(1), setOf(own), emptySet(), null, null, mood = 3)))
            .isEqualTo(ReviewResult.Rejected(ReviewAvailability.ALREADY_DONE))
        assertThat(db.activeLogs()).hasSize(1) // la segunda no desmarcó nada
    }

    @Test
    fun `no hay revision del dia anterior al alta`() = runTest {
        setUp()
        assertThat(repos.review.confirm(ReviewDraft(NOV30, emptySet(), emptySet(), null, null, mood = 3)))
            .isEqualTo(ReviewResult.Rejected(ReviewAvailability.NOT_APPLICABLE))
    }

    @Test
    fun `la revision ignora habitos no programados ayer`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        val result = repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(own, "inventado"), null, null, mood = 3))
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
        assertThat(repos.review.confirm(ReviewDraft(dec(1), seen, seen, 7f, null, mood = 3))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs().map { it.habitId }).containsExactly(own)
    }

    @Test
    fun `la revision puede retirar el registro de un habito archivado ese mismo dia`() = runTest {
        val (own) = setUp()
        repos.log.setDone(own, dec(1), done = true)
        repos.habit.archive(own) // archivado el mismo día 1
        dates.set(dec(2))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), setOf(own), emptySet(), null, null, mood = 3))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs()).isEmpty()
        assertThat(repos.log.observeLogs().first().sumOf { it.minutes }).isEqualTo(0)
    }

    @Test
    fun `volver atras de zona horaria no reabre un dia ya revisado`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        repos.review.confirm(ReviewDraft(dec(1), emptySet(), emptySet(), null, null, mood = 3))
        dates.set(dec(1)) // el reloj vuelve al día 1 por un cambio de zona
        assertThat(repos.log.setDone(own, dec(1), done = true))
            .isEqualTo(LogResult.Rejected(LogCheck.DAY_CLOSED_BY_REVIEW))
    }

    // ---- Alarma del hábito (D-042) ----

    @Test
    fun `la alarma de un habito se cambia sin tocar su historia y no en uno archivado`() = runTest {
        val (own) = setUp()
        assertThat(repos.log.setDone(own, dec(1), done = true)).isEqualTo(LogResult.Ok)
        val before = db.activeLogs()
        assertThat(repos.habit.setAlarm(own, true)).isEqualTo(HabitWriteResult.Ok)
        assertThat(repos.habit.observeHabits().first().first { it.habit.id == own }.habit.alarm).isTrue()
        assertThat(db.activeLogs()).isEqualTo(before)
        assertThat(repos.habit.setAlarm("nadie", true)).isEqualTo(HabitWriteResult.UnknownHabit)
        dates.set(dec(2))
        repos.habit.archive(own)
        assertThat(repos.habit.setAlarm(own, false)).isEqualTo(HabitWriteResult.AlreadyArchived)
        assertThat(repos.habit.observeHabits().first().first { it.habit.id == own }.habit.alarm).isTrue()
    }

    // ---- Programación versionada ----

    @Test
    fun `archivar hoy y registrar ayer desde la revision`() = runTest {
        val (own) = setUp()
        dates.set(dec(2))
        assertThat(repos.habit.archive(own)).isEqualTo(HabitWriteResult.Ok)
        assertThat(repos.log.setDone(own, dec(2), done = true)).isEqualTo(LogResult.Rejected(LogCheck.NOT_SCHEDULED))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(own), null, null, mood = 3))).isEqualTo(ReviewResult.Ok)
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
        assertThat(db.activeLogs().single().minutes).isEqualTo(30)
        assertThat(repos.log.setDone(own, dec(1), done = false)).isEqualTo(LogResult.Rejected(LogCheck.NOT_SCHEDULED))
        assertThat(db.activeLogs()).hasSize(1)

        // Al día siguiente la revisión lo muestra y lo puede retirar (D-010, punto 5).
        dates.set(dec(2))
        assertThat(repos.review.confirm(ReviewDraft(dec(1), setOf(own), emptySet(), null, null, mood = 3))).isEqualTo(ReviewResult.Ok)
        assertThat(db.activeLogs()).isEmpty()
        assertThat(db.logs.value.values.single().sync.isDeleted).isTrue()
    }

    @Test
    fun `archivar o reprogramar nunca afecta a un dia ya cerrado por la revision`() = runTest {
        val (own, other) = setUp() // alta el día 1
        dates.set(dec(3))
        assertThat(repos.review.confirm(ReviewDraft(dec(2), emptySet(), emptySet(), null, null, mood = 3))).isEqualTo(ReviewResult.Ok)
        // Un cambio de zona horaria devuelve el reloj al día 2, ya cerrado.
        dates.set(dec(2))

        assertThat(repos.habit.archive(own)).isEqualTo(HabitWriteResult.Ok)
        assertThat(repos.habit.reschedule(other, Cadence.Days(setOf(DayOfWeek.MONDAY)))).isEqualTo(HabitWriteResult.Ok)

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
        repos.habit.reschedule(own, Cadence.Days(setOf(DayOfWeek.MONDAY)))
        repos.habit.reschedule(own, Cadence.Days(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY)))
        val item = repos.habit.observeHabits().first().first { it.habit.id == own }

        assertThat(item.schedules).hasSize(2)
        assertThat(isScheduled(item, dec(5))).isTrue() // sábado anterior: versión diaria
        assertThat(isScheduled(item, dec(12))).isFalse() // sábado siguiente: versión nueva
        assertThat(isScheduled(item, dec(8))).isTrue()
        assertThat(repos.habit.reschedule(own, Cadence.Days(emptySet()))).isInstanceOf(HabitWriteResult.Invalid::class.java)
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

    // ---- Ajustes (Fase 4) ----

    @Test
    fun `ajustes cambian nombre, nacimiento, horizonte y hora y dejan el perfil pendiente de subir`() = runTest {
        setUp()
        val before = db.profiles.value.values.single()
        assertThat(repos.profile.updateName("  Trinity ")).isEqualTo(ProfileWriteResult.OK)
        assertThat(repos.profile.updateBirthDate(LocalDate(1995, 6, 15))).isEqualTo(ProfileWriteResult.OK)
        assertThat(repos.profile.updateLifeHorizon(90)).isEqualTo(ProfileWriteResult.OK)
        assertThat(repos.profile.updateReviewTime(LocalTime(6, 45))).isEqualTo(ProfileWriteResult.OK)
        val profile = repos.profile.observeProfile().first()!!
        assertThat(profile.name).isEqualTo("Trinity")
        assertThat(profile.birthDate).isEqualTo(LocalDate(1995, 6, 15))
        assertThat(profile.lifeHorizonYears).isEqualTo(90)
        assertThat(profile.reviewTime).isEqualTo(LocalTime(6, 45))
        assertThat(profile.startDate).isEqualTo(dec(1)) // el inicio no cambia
        val row = db.profiles.value.values.single()
        assertThat(row.sync.syncStatus).isEqualTo(SyncStatus.PENDING)
        assertThat(row.sync.updatedAt).isGreaterThan(before.sync.updatedAt)
    }

    @Test
    fun `cada ajuste por separado deja pendiente de subir un perfil ya subido (Codex F4-11)`() = runTest {
        setUp()
        val edits: List<suspend () -> ProfileWriteResult> = listOf(
            { repos.profile.updateName("Trinity") },
            { repos.profile.updateBirthDate(LocalDate(1995, 6, 15)) },
            { repos.profile.updateLifeHorizon(90) },
            { repos.profile.updateReviewTime(LocalTime(6, 45)) },
        )
        edits.forEachIndexed { i, write ->
            val synced = db.profiles.value.mapValues { (_, p) -> p.copy(sync = p.sync.copy(syncStatus = SyncStatus.SYNCED)) }
            db.profiles.value = synced
            assertThat(write()).isEqualTo(ProfileWriteResult.OK)
            val row = db.profiles.value.values.single()
            assertWithMessage("ajuste $i").that(row.sync.syncStatus).isEqualTo(SyncStatus.PENDING)
            assertWithMessage("ajuste $i").that(row.sync.updatedAt).isGreaterThan(synced.values.single().sync.updatedAt)
        }
    }

    @Test
    fun `ajustes invalidos no escriben nada`() = runTest {
        assertThat(repos.profile.updateName("Neo")).isEqualTo(ProfileWriteResult.NO_PROFILE)
        setUp()
        assertThat(repos.profile.updateName(" ")).isEqualTo(ProfileWriteResult.INVALID)
        assertThat(repos.profile.updateBirthDate(dec(2))).isEqualTo(ProfileWriteResult.INVALID) // futuro
        assertThat(repos.profile.updateLifeHorizon(101)).isEqualTo(ProfileWriteResult.INVALID)
        assertThat(repos.profile.setFutureSelf(FutureSelf(Area.MIND, "x", 150))).isEqualTo(ProfileWriteResult.INVALID)
        assertThat(repos.profile.observeProfile().first()!!.name).isEqualTo("Neo")
        assertThat(repos.profile.observeFutureSelf().first()).isEmpty()
    }

    @Test
    fun `el yo futuro se guarda por area y se puede cambiar`() = runTest {
        setUp()
        assertThat(repos.profile.setFutureSelf(FutureSelf(Area.BODY, " 75 kg ", 800))).isEqualTo(ProfileWriteResult.OK)
        assertThat(repos.profile.setFutureSelf(FutureSelf(Area.BODY, "80 kg", 900))).isEqualTo(ProfileWriteResult.OK)
        assertThat(repos.profile.observeFutureSelf().first()).containsExactly(FutureSelf(Area.BODY, "80 kg", 900))
    }

    @Test
    fun `reordenar cambia solo el orden de la lista`() = runTest {
        val ids = setUp()
        repos.habit.create(HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.TimesPerWeek(2)))
        val all = repos.habit.observeHabits().first().map { it.habit.id }
        assertThat(all.take(2)).isEqualTo(ids)
        val reversed = all.reversed()
        assertThat(repos.habit.reorder(reversed)).isEqualTo(HabitWriteResult.Ok)
        assertThat(repos.habit.observeHabits().first().map { it.habit.id }).isEqualTo(reversed)
        assertThat(repos.habit.reorder(listOf("nope"))).isEqualTo(HabitWriteResult.UnknownHabit)
    }
}
