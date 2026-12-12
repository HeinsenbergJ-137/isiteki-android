package com.isiteki.app.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.repository.MilestoneLedger
import com.isiteki.app.data.repository.RoomHabitRepository
import com.isiteki.app.data.repository.RoomMorningReviewRepository
import com.isiteki.app.data.repository.RoomProfileRepository
import com.isiteki.app.data.repository.RoomTaskRepository
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitTemplates
import com.isiteki.app.domain.rules.OnboardingHabit
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Lo que `FakeDatabase` no puede demostrar, con Room real (ARCHITECTURE.md §7.3): restricciones
 * del esquema, vuelta atrás real de una transacción y transacciones simultáneas. Se usa una base
 * en archivo (no en memoria) para que el modo de diario y los bloqueos sean los de la app.
 */
// Nombres con guiones bajos: DEX no admite espacios en nombres de métodos por debajo de API 30.
@RunWith(AndroidJUnit4::class)
class RoomContractTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = run {
        context.deleteDatabase(TEST_DB)
        Room.databaseBuilder(context, IsitekiDatabase::class.java, TEST_DB).build()
    }
    private val dates = TestDates(LocalDate(2026, 12, 6))
    private val tx = RoomTransactionRunner(db)
    private val profiles = RoomProfileRepository(db.profileDao(), db.habitDao(), db.habitScheduleDao(), db.futureSelfDao(), tx, dates)
    private val habits = RoomHabitRepository(
        db.profileDao(),
        db.habitDao(),
        db.habitScheduleDao(),
        db.morningReviewDao(),
        tx,
        dates,
    )

    private fun reviews(reviewDao: MorningReviewDao = db.morningReviewDao()) = RoomMorningReviewRepository(
        db.profileDao(),
        db.habitDao(),
        db.habitScheduleDao(),
        db.habitLogDao(),
        reviewDao,
        db.habitDayPlanDao(),
        db.dayNoteDao(),
        tx,
        dates,
        MilestoneLedger(db.profileDao(), db.habitDao(), db.habitScheduleDao(), db.habitLogDao(), reviewDao, db.milestoneDao(), dates),
    )

    private val input = OnboardingInput(
        name = "Neo",
        birthDate = null,
        habits = listOf(
            OnboardingHabit(HabitDraft("Entrenar", Area.BODY, HabitType.NON_NEGOTIABLE, 30, EVERY_DAY)),
            OnboardingHabit(HabitTemplates.first().toDraft(), HabitTemplates.first().key),
        ),
        reviewTime = LocalTime(7, 30),
    )

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun los_indices_unicos_y_las_claves_foraneas_se_cumplen() = runBlocking<Unit> {
        assertThat(profiles.completeOnboarding(input)).isInstanceOf(SetupResult.Ok::class.java)
        val habitId = habits.observeHabits().first().first().habit.id
        val sql = db.openHelper.writableDatabase
        val row = "'2026-12-06', 20, 'HEALTH', 0, 1, 1, NULL, 'PENDING', 0)"

        sql.execSQL("INSERT INTO habit_logs VALUES ('l1', '$habitId', $row")
        // UNIQUE(habit_id, local_date): otro id para el mismo hábito y día.
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("INSERT INTO habit_logs VALUES ('l2', '$habitId', $row")
        }
        // Clave foránea: registro de un hábito que no existe.
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("INSERT INTO habit_logs VALUES ('l3', 'no-existe', $row")
        }
        // UNIQUE(habit_id, effective_from) en la programación.
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL(
                "INSERT INTO habit_schedules (id, habit_id, effective_from, days_of_week, times_per_week, created_at, " +
                    "updated_at, server_revision, sync_status, is_deleted) " +
                    "VALUES ('s-otro', '$habitId', '2026-12-06', 'MONDAY', NULL, 1, 1, NULL, 'PENDING', 0)",
            )
        }
    }

    @Test
    fun si_confirm_falla_a_mitad_no_queda_nada_escrito() = runBlocking<Unit> {
        profiles.completeOnboarding(input)
        val ids = habits.observeHabits().first().map { it.habit.id }.toSet()
        dates.date = LocalDate(2026, 12, 7)
        val failing = object : MorningReviewDao by db.morningReviewDao() {
            override suspend fun upsert(review: MorningReviewEntity) = error("Fallo simulado de disco")
        }
        val draft = ReviewDraft(LocalDate(2026, 12, 6), emptySet(), ids, 7f, "Hito", mood = 3)

        assertThrows(IllegalStateException::class.java) { runBlocking { reviews(failing).confirm(draft) } }

        // Las altas de registros escritas antes del fallo se deshicieron con la transacción.
        assertThat(db.habitLogDao().getActiveOn(LocalDate(2026, 12, 6))).isEmpty()
        assertThat(db.morningReviewDao().observeAll().first()).isEmpty()
    }

    @Test
    fun latestConfirmedDate_devuelve_el_ultimo_dia_revisado_como_fecha() = runBlocking<Unit> {
        profiles.completeOnboarding(input)
        val profileId = db.profileDao().get()!!.id
        assertThat(db.morningReviewDao().latestConfirmedDate(profileId)).isNull()
        dates.date = LocalDate(2026, 12, 7)
        assertThat(reviews().confirm(ReviewDraft(LocalDate(2026, 12, 6), emptySet(), emptySet(), null, null, mood = 3)))
            .isEqualTo(ReviewResult.Ok)
        assertThat(db.morningReviewDao().latestConfirmedDate(profileId)).isEqualTo(LocalDate(2026, 12, 6))
    }

    @Test
    fun dos_onboardings_simultaneos_crean_un_solo_perfil() = runBlocking<Unit> {
        val results = withContext(Dispatchers.Default) {
            List(2) { async { profiles.completeOnboarding(input) } }.awaitAll()
        }
        assertThat(results.count { it is SetupResult.Ok }).isEqualTo(1)
        assertThat(results.count { it == SetupResult.AlreadySetUp }).isEqualTo(1)
        assertThat(habits.observeHabits().first()).hasSize(2)
    }

    @Test
    fun dos_confirmaciones_simultaneas_dan_un_Ok_y_un_Rejected() = runBlocking<Unit> {
        profiles.completeOnboarding(input)
        dates.date = LocalDate(2026, 12, 7)
        val draft = ReviewDraft(LocalDate(2026, 12, 6), emptySet(), emptySet(), 7f, null, mood = 3)
        val repo = reviews()
        val results = withContext(Dispatchers.Default) {
            List(2) { async { repo.confirm(draft) } }.awaitAll()
        }
        assertThat(results).containsExactly(ReviewResult.Ok, ReviewResult.Rejected(ReviewAvailability.ALREADY_DONE))
    }

    @Test
    fun completar_y_borrar_a_la_vez_deja_siempre_la_tarea_borrada() = runBlocking<Unit> {
        // O-007: con Room real, la carrera completar/borrar nunca revive la tarea ni pierde el borrado.
        profiles.completeOnboarding(input)
        val tasks = RoomTaskRepository(db.profileDao(), db.taskDao(), tx, dates)
        repeat(20) {
            val task = (tasks.add("Carrera $it") as TaskResult.Ok).task
            val (done, deleted) = withContext(Dispatchers.Default) {
                val a = async { tasks.setDone(task.id, true) }
                val b = async { tasks.delete(task.id) }
                a.await() to b.await()
            }
            assertThat(deleted).isInstanceOf(TaskResult.Ok::class.java)
            assertThat(done is TaskResult.Ok || done == TaskResult.NotFound).isTrue()
            val row = checkNotNull(db.taskDao().getAny(task.id))
            assertThat(row.sync.isDeleted).isTrue()
            assertThat(db.taskDao().get(task.id)).isNull()
        }
        assertThat(tasks.observeTasks().first()).isEmpty()
    }

    @Test
    fun observeHabits_no_emite_habitos_sin_programacion() = runBlocking<Unit> {
        val emissions = mutableListOf<List<HabitWithSchedules>>()
        val job = launch(Dispatchers.Default) { habits.observeHabits().collect { emissions += it } }
        profiles.completeOnboarding(input)
        // Espera a que el observador reciba el estado final.
        withTimeout(5_000) {
            while (emissions.lastOrNull()?.size != 2) delay(10)
        }
        job.cancel()
        assertThat(emissions.flatten().all { it.schedules.isNotEmpty() }).isTrue()
    }

    /** Reloj fijo y modificable: los tests instrumentados no ven `FakeDateProvider` (vive en `test`). */
    private class TestDates(start: LocalDate) : DateProvider {
        private val flow = MutableStateFlow(start)
        var date: LocalDate
            get() = flow.value
            set(value) {
                flow.value = value
            }
        override val today: StateFlow<LocalDate> = flow
        override val timeOfDay: StateFlow<LocalTime> = MutableStateFlow(LocalTime(12, 0))
        override fun currentDate(): LocalDate = date
        private var millis = 1_000L
        override fun nowMillis(): Long = ++millis
    }

    private companion object {
        const val TEST_DB = "room-contract-test.db"
    }
}
