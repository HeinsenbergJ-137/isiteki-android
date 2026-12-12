package com.isiteki.app.testing

import com.isiteki.app.data.local.DayNoteDao
import com.isiteki.app.data.local.DayNoteEntity
import com.isiteki.app.data.local.FutureSelfDao
import com.isiteki.app.data.local.FutureSelfEntity
import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitDayPlanDao
import com.isiteki.app.data.local.HabitDayPlanEntity
import com.isiteki.app.data.local.HabitEntity
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitLogEntity
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.HabitScheduleEntity
import com.isiteki.app.data.local.HabitWithScheduleRows
import com.isiteki.app.data.local.LifeMarkDao
import com.isiteki.app.data.local.LifeMarkEntity
import com.isiteki.app.data.local.MilestoneDao
import com.isiteki.app.data.local.MilestoneEntity
import com.isiteki.app.data.local.MilestoneSeedEntity
import com.isiteki.app.data.local.MonthPlanDao
import com.isiteki.app.data.local.MonthPlanEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.MorningReviewEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.TaskEntity
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.repository.MilestoneLedger
import com.isiteki.app.data.repository.RoomDayNoteRepository
import com.isiteki.app.data.repository.RoomDayPlanRepository
import com.isiteki.app.data.repository.RoomHabitLogRepository
import com.isiteki.app.data.repository.RoomHabitRepository
import com.isiteki.app.data.repository.RoomJournalRepository
import com.isiteki.app.data.repository.RoomLifeMarkRepository
import com.isiteki.app.data.repository.RoomMilestoneRepository
import com.isiteki.app.data.repository.RoomMonthPlanRepository
import com.isiteki.app.data.repository.RoomMorningReviewRepository
import com.isiteki.app.data.repository.RoomProfileRepository
import com.isiteki.app.data.repository.RoomTaskRepository
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** Todas las tablas en un único valor: una transacción se publica entera o no se publica. */
data class Tables(
    val profiles: Map<String, ProfileEntity> = emptyMap(),
    val habits: Map<String, HabitEntity> = emptyMap(),
    val schedules: Map<String, HabitScheduleEntity> = emptyMap(),
    val logs: Map<String, HabitLogEntity> = emptyMap(),
    val reviews: Map<String, MorningReviewEntity> = emptyMap(),
    val futureSelf: Map<Area, FutureSelfEntity> = emptyMap(),
    val plans: Map<String, HabitDayPlanEntity> = emptyMap(),
    val monthPlans: Map<YearMonth, MonthPlanEntity> = emptyMap(),
    val dayNotes: Map<LocalDate, DayNoteEntity> = emptyMap(),
    val milestones: Map<String, MilestoneEntity> = emptyMap(),
    val milestoneSeeds: Set<String> = emptySet(),
    val lifeMarks: Map<String, LifeMarkEntity> = emptyMap(),
    val tasks: Map<String, TaskEntity> = emptyMap(),
)

/**
 * Base de datos en memoria con las mismas restricciones que Room que importan aquí
 * (clave primaria, filtros de tombstone) y transacciones como las de Room: las escrituras de
 * una transacción se ven dentro de ella, se publican **juntas** al terminar (los observadores
 * nunca ven un estado intermedio) y, si el bloque lanza, se descartan.
 */
class FakeDatabase {
    private val state = MutableStateFlow(Tables())

    /** Copia de trabajo de la transacción en curso; `null` fuera de una transacción. */
    private var working: Tables? = null

    private var current: Tables
        get() = working ?: state.value
        set(value) {
            if (working != null) working = value else state.value = value
        }

    /** Vista mutable de una tabla (`db.logs.value += id to fila` sigue funcionando en los tests). */
    inner class Table<E>(private val read: (Tables) -> Map<String, E>, private val write: (Tables, Map<String, E>) -> Tables) {
        var value: Map<String, E>
            get() = read(current)
            set(rows) {
                current = write(current, rows)
            }
    }

    val profiles = Table({ it.profiles }, { t, r -> t.copy(profiles = r) })
    val habits = Table({ it.habits }, { t, r -> t.copy(habits = r) })
    val schedules = Table({ it.schedules }, { t, r -> t.copy(schedules = r) })
    val logs = Table({ it.logs }, { t, r -> t.copy(logs = r) })
    val reviews = Table({ it.reviews }, { t, r -> t.copy(reviews = r) })
    val plans = Table({ it.plans }, { t, r -> t.copy(plans = r) })
    val tasks = Table({ it.tasks }, { t, r -> t.copy(tasks = r) })

    /** Tareas (v10): el DAO falso vive en `FakeTaskDao.kt`, sobre esta misma tabla y transacción. */
    val taskDao = FakeTaskDao(tasks) { read -> published { read(it.tasks) } }

    /** Observa lo publicado (confirmado), como el InvalidationTracker de Room. */
    private fun <T> published(read: (Tables) -> T): Flow<T> = state.map(read).distinctUntilChanged()

    /** Si es `true`, la siguiente escritura de revisión lanza (simula un fallo a mitad de transacción). */
    var failNextReviewWrite = false

    var transactions = 0
        private set

    val tx = object : TransactionRunner {
        override suspend fun <R> inTransaction(block: suspend () -> R): R {
            // Transacción anidada: se une a la exterior, como withTransaction.
            if (working != null) return block()
            transactions++
            working = state.value
            return try {
                val result = block()
                state.value = working!!
                result
            } finally {
                working = null
            }
        }
    }

    val profileDao = object : ProfileDao {
        private fun first(t: Tables) = t.profiles.values.filter { !it.sync.isDeleted }.minByOrNull { it.sync.createdAt }
        override fun observe(): Flow<ProfileEntity?> = published { first(it) }
        override suspend fun get(): ProfileEntity? = first(current)
        override suspend fun insert(profile: ProfileEntity) {
            check(profile.id !in profiles.value) { "PK duplicada" }
            profiles.value += profile.id to profile
        }
        override suspend fun upsert(profile: ProfileEntity) {
            profiles.value += profile.id to profile
        }
    }

    val futureSelfDao = object : FutureSelfDao {
        override fun observeAll(): Flow<List<FutureSelfEntity>> = published { t -> t.futureSelf.values.sortedBy { it.area.name } }
        override suspend fun upsert(item: FutureSelfEntity) {
            current = current.copy(futureSelf = current.futureSelf + (item.area to item))
        }
    }

    /** Plan del mes (v7): local, sin sync. */
    val monthPlanDao = object : MonthPlanDao {
        override fun observeAll(): Flow<List<MonthPlanEntity>> = published { t -> t.monthPlans.values.sortedBy { it.month } }
        override suspend fun get(month: YearMonth): MonthPlanEntity? = current.monthPlans[month]
        override suspend fun upsert(plan: MonthPlanEntity) {
            current = current.copy(monthPlans = current.monthPlans + (plan.month to plan))
        }
    }

    /** «Lo mejor del día» (v7): local, sin sync. Las filas vacías no se leen como nota. */
    val dayNoteDao = object : DayNoteDao {
        override fun observeAll(): Flow<List<DayNoteEntity>> =
            published { t -> t.dayNotes.values.filter { it.bestOfDay != "" }.sortedBy { it.localDate } }
        override suspend fun find(date: LocalDate): DayNoteEntity? = current.dayNotes[date]
        override suspend fun upsert(note: DayNoteEntity) {
            current = current.copy(dayNotes = current.dayNotes + (note.localDate to note))
        }
    }

    fun dayNotes(): Map<LocalDate, DayNoteEntity> = current.dayNotes

    /** Hitos (v8): local, sin sync. `upsert` reemplaza por id, como `@Upsert`. */
    val milestoneDao = object : MilestoneDao {
        private fun all(t: Tables) = t.milestones.values.sortedWith(compareBy({ it.achievedOn }, { it.id }))
        override fun observeAll(): Flow<List<MilestoneEntity>> = published { all(it) }
        override suspend fun getAll(): List<MilestoneEntity> = all(current)
        override suspend fun upsert(milestones: List<MilestoneEntity>) {
            current = current.copy(milestones = current.milestones + milestones.associateBy { it.id })
        }
        override suspend fun isSeeded(profileId: String): Boolean = profileId in current.milestoneSeeds
        override suspend fun markSeeded(seed: MilestoneSeedEntity) {
            current = current.copy(milestoneSeeds = current.milestoneSeeds + seed.profileId)
        }
        override suspend fun markCelebrated(id: String) {
            val row = current.milestones[id] ?: return
            current = current.copy(milestones = current.milestones + (id to row.copy(celebrated = true)))
        }
    }

    fun milestones(): Map<String, MilestoneEntity> = current.milestones

    fun milestoneSeeds(): Set<String> = current.milestoneSeeds

    /** Vacía hitos y marcas de siembra: los datos quedan como llegan de la v7 (o de un escenario). */
    fun forgetMilestones() {
        current = current.copy(milestones = emptyMap(), milestoneSeeds = emptySet())
    }

    fun monthPlans(): Map<YearMonth, MonthPlanEntity> = current.monthPlans

    /** Fechas marcadas en VIDA (v9): local, sin sync. Las filas con etiqueta vacía son marcas borradas. */
    val lifeMarkDao = object : LifeMarkDao {
        override fun observeAll(): Flow<List<LifeMarkEntity>> =
            published { t -> t.lifeMarks.values.filter { it.label.isNotEmpty() }.sortedWith(compareBy({ it.date }, { it.createdAt })) }
        override suspend fun count(profileId: String): Int = current.lifeMarks.values.count {
            it.profileId == profileId &&
                it.label.isNotEmpty()
        }
        override suspend fun find(id: String): LifeMarkEntity? = current.lifeMarks[id]
        override suspend fun upsert(mark: LifeMarkEntity) {
            current = current.copy(lifeMarks = current.lifeMarks + (mark.id to mark))
        }
    }

    fun lifeMarks(): Map<String, LifeMarkEntity> = current.lifeMarks

    val habitDao = object : HabitDao {
        private fun active(t: Tables) = t.habits.values.filter { !it.sync.isDeleted }.sortedWith(compareBy({ it.sortOrder }, { it.title }))

        // Un único estado: hábitos y programación salen del mismo valor, como la consulta @Transaction.
        override fun observeWithSchedules(): Flow<List<HabitWithScheduleRows>> = published { t ->
            val byHabit = t.schedules.values.groupBy { it.habitId }
            active(t).map { HabitWithScheduleRows(it, byHabit[it.id].orEmpty()) }
        }
        override suspend fun getAll(): List<HabitEntity> = active(current)
        override suspend fun get(id: String): HabitEntity? = habits.value[id]?.takeIf { !it.sync.isDeleted }
        override suspend fun maxSortOrder(): Int? = habits.value.values.maxOfOrNull { it.sortOrder }
        override suspend fun upsert(habit: HabitEntity) {
            habits.value += habit.id to habit
        }
    }

    val scheduleDao = object : HabitScheduleDao {
        private fun active() = schedules.value.values.filter {
            !it.sync.isDeleted
        }.sortedWith(compareBy({ it.habitId }, { it.effectiveFrom }))
        override suspend fun getAll(): List<HabitScheduleEntity> = active()
        override suspend fun getForHabit(habitId: String) = active().filter { it.habitId == habitId }
        override suspend fun upsert(schedule: HabitScheduleEntity) {
            val clash = schedules.value.values.any {
                it.id != schedule.id && it.habitId == schedule.habitId && it.effectiveFrom == schedule.effectiveFrom
            }
            check(!clash) { "UNIQUE(habit_id, effective_from)" }
            schedules.value += schedule.id to schedule
        }
    }

    val logDao = object : HabitLogDao {
        override fun observeActive(): Flow<List<HabitLogEntity>> =
            published { t -> t.logs.values.filter { !it.sync.isDeleted }.sortedBy { it.localDate } }
        override suspend fun getActive() = logs.value.values.filter { !it.sync.isDeleted }.sortedBy { it.localDate }
        override suspend fun getActiveOn(date: LocalDate) =
            logs.value.values.filter { it.localDate == date && !it.sync.isDeleted }
        override suspend fun find(habitId: String, date: LocalDate) =
            logs.value.values.firstOrNull { it.habitId == habitId && it.localDate == date }
        override suspend fun upsert(log: HabitLogEntity) {
            val clash = logs.value.values.any { it.id != log.id && it.habitId == log.habitId && it.localDate == log.localDate }
            check(!clash) { "UNIQUE(habit_id, local_date)" }
            logs.value += log.id to log
        }
    }

    val planDao = object : HabitDayPlanDao {
        override fun observeActive(): Flow<List<HabitDayPlanEntity>> =
            published { t -> t.plans.values.filter { !it.sync.isDeleted }.sortedBy { it.localDate } }
        override suspend fun find(habitId: String, date: LocalDate) =
            plans.value.values.firstOrNull { it.habitId == habitId && it.localDate == date }
        override suspend fun upsert(plan: HabitDayPlanEntity) {
            check(plan.habitId in habits.value) { "FOREIGN KEY(habit_id)" }
            val clash = plans.value.values.any { it.id != plan.id && it.habitId == plan.habitId && it.localDate == plan.localDate }
            check(!clash) { "UNIQUE(habit_id, local_date)" }
            plans.value += plan.id to plan
        }
    }

    val reviewDao = object : MorningReviewDao {
        override fun observeAll(): Flow<List<MorningReviewEntity>> =
            published { t -> t.reviews.values.filter { !it.sync.isDeleted }.sortedBy { it.localDate } }
        override suspend fun getAll() = reviews.value.values.filter { !it.sync.isDeleted }.sortedBy { it.localDate }
        override suspend fun find(profileId: String, date: LocalDate) =
            reviews.value.values.firstOrNull { it.profileId == profileId && it.localDate == date }
        override suspend fun upsert(review: MorningReviewEntity) {
            if (failNextReviewWrite) {
                failNextReviewWrite = false
                error("Fallo simulado de disco")
            }
            reviews.value += review.id to review
        }
        override suspend fun latestConfirmedDate(profileId: String) =
            reviews.value.values.filter { it.profileId == profileId && !it.sync.isDeleted }.maxOfOrNull { it.localDate }
    }

    fun activeLogs() = logs.value.values.filter { !it.sync.isDeleted }

    /** Libro de hitos sobre estas tablas (D-034). */
    fun ledger(dates: DateProvider) = MilestoneLedger(profileDao, habitDao, scheduleDao, logDao, reviewDao, milestoneDao, dates)

    fun repositories(dates: DateProvider) = Repos(
        profile = RoomProfileRepository(profileDao, habitDao, scheduleDao, futureSelfDao, tx, dates),
        habit = RoomHabitRepository(profileDao, habitDao, scheduleDao, reviewDao, tx, dates),
        log = RoomHabitLogRepository(profileDao, habitDao, scheduleDao, logDao, reviewDao, planDao, tx, dates, ledger(dates)),
        review = RoomMorningReviewRepository(
            profileDao, habitDao, scheduleDao, logDao, reviewDao, planDao, dayNoteDao, tx, dates, ledger(dates),
        ),
        journal = RoomJournalRepository(dates, profileDao, habitDao, logDao, reviewDao, dayNoteDao),
        plan = RoomDayPlanRepository(profileDao, habitDao, scheduleDao, logDao, reviewDao, planDao, tx, dates),
        monthPlan = RoomMonthPlanRepository(profileDao, habitDao, scheduleDao, reviewDao, monthPlanDao, tx, dates),
        dayNote = RoomDayNoteRepository(profileDao, reviewDao, dayNoteDao, tx, dates),
        milestone = RoomMilestoneRepository(milestoneDao, ledger(dates), tx),
        lifeMark = RoomLifeMarkRepository(profileDao, lifeMarkDao, tx, dates),
        task = RoomTaskRepository(profileDao, taskDao, tx, dates),
    )

    data class Repos(
        val profile: RoomProfileRepository,
        val habit: RoomHabitRepository,
        val log: RoomHabitLogRepository,
        val review: RoomMorningReviewRepository,
        val journal: RoomJournalRepository,
        val plan: RoomDayPlanRepository,
        val monthPlan: RoomMonthPlanRepository,
        val dayNote: RoomDayNoteRepository,
        val milestone: RoomMilestoneRepository,
        val lifeMark: RoomLifeMarkRepository,
        val task: RoomTaskRepository,
    )
}
