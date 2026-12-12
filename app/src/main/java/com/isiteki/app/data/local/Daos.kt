package com.isiteki.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

// DAOs como interfaces: los repositorios dependen de ellas y los tests usan fakes en memoria.
// Las lecturas para el dominio filtran is_deleted = 0. Las escrituras compuestas las agrupa
// el repositorio en una transacción (TransactionRunner).

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles WHERE is_deleted = 0 ORDER BY created_at LIMIT 1")
    fun observe(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profiles WHERE is_deleted = 0 ORDER BY created_at LIMIT 1")
    suspend fun get(): ProfileEntity?

    @Insert
    suspend fun insert(profile: ProfileEntity)

    @Upsert
    suspend fun upsert(profile: ProfileEntity)
}

@Dao
interface HabitDao {
    /**
     * Hábitos con su programación en una sola consulta: Room lee ambas tablas en la misma
     * transacción y vuelve a emitir cuando cambia cualquiera de las dos, sin estados intermedios.
     */
    @Transaction
    @Query("SELECT * FROM habits WHERE is_deleted = 0 ORDER BY sort_order, title")
    fun observeWithSchedules(): Flow<List<HabitWithScheduleRows>>

    @Query("SELECT * FROM habits WHERE is_deleted = 0 ORDER BY sort_order, title")
    suspend fun getAll(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE id = :id AND is_deleted = 0")
    suspend fun get(id: String): HabitEntity?

    /** Mayor `sort_order` (archivados incluidos), o `null` si no hay hábitos. */
    @Query("SELECT MAX(sort_order) FROM habits WHERE is_deleted = 0")
    suspend fun maxSortOrder(): Int?

    @Upsert
    suspend fun upsert(habit: HabitEntity)
}

@Dao
interface HabitScheduleDao {
    @Query("SELECT * FROM habit_schedules WHERE is_deleted = 0 ORDER BY habit_id, effective_from")
    suspend fun getAll(): List<HabitScheduleEntity>

    @Query("SELECT * FROM habit_schedules WHERE habit_id = :habitId AND is_deleted = 0 ORDER BY effective_from")
    suspend fun getForHabit(habitId: String): List<HabitScheduleEntity>

    @Upsert
    suspend fun upsert(schedule: HabitScheduleEntity)
}

@Dao
interface HabitLogDao {
    @Query("SELECT * FROM habit_logs WHERE is_deleted = 0 ORDER BY local_date")
    fun observeActive(): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs WHERE is_deleted = 0 ORDER BY local_date")
    suspend fun getActive(): List<HabitLogEntity>

    @Query("SELECT * FROM habit_logs WHERE local_date = :date AND is_deleted = 0")
    suspend fun getActiveOn(date: LocalDate): List<HabitLogEntity>

    /** Incluye tombstones: al volver a marcar se reutiliza la misma fila. */
    @Query("SELECT * FROM habit_logs WHERE habit_id = :habitId AND local_date = :date")
    suspend fun find(habitId: String, date: LocalDate): HabitLogEntity?

    @Upsert
    suspend fun upsert(log: HabitLogEntity)
}

/** Planes de un día (D-028). Misma convención que [HabitLogDao]. */
@Dao
interface HabitDayPlanDao {
    @Query("SELECT * FROM habit_day_plans WHERE is_deleted = 0 ORDER BY local_date")
    fun observeActive(): Flow<List<HabitDayPlanEntity>>

    /** Incluye tombstones: al volver a planificar se reutiliza la misma fila. */
    @Query("SELECT * FROM habit_day_plans WHERE habit_id = :habitId AND local_date = :date")
    suspend fun find(habitId: String, date: LocalDate): HabitDayPlanEntity?

    @Upsert
    suspend fun upsert(plan: HabitDayPlanEntity)
}

@Dao
interface MorningReviewDao {
    @Query("SELECT * FROM morning_reviews WHERE is_deleted = 0 ORDER BY local_date")
    fun observeAll(): Flow<List<MorningReviewEntity>>

    @Query("SELECT * FROM morning_reviews WHERE is_deleted = 0 ORDER BY local_date")
    suspend fun getAll(): List<MorningReviewEntity>

    @Query("SELECT * FROM morning_reviews WHERE profile_id = :profileId AND local_date = :date")
    suspend fun find(profileId: String, date: LocalDate): MorningReviewEntity?

    /** Último día cerrado por una revisión confirmada (las fechas ISO se ordenan como texto). */
    @Query("SELECT MAX(local_date) FROM morning_reviews WHERE profile_id = :profileId AND is_deleted = 0")
    suspend fun latestConfirmedDate(profileId: String): LocalDate?

    @Upsert
    suspend fun upsert(review: MorningReviewEntity)
}

/** Yo futuro: tabla local, sin sync (D-024, punto 4). */
@Dao
interface FutureSelfDao {
    @Query("SELECT * FROM future_self ORDER BY area")
    fun observeAll(): Flow<List<FutureSelfEntity>>

    @Upsert
    suspend fun upsert(item: FutureSelfEntity)
}

/** Planes del mes (v7, D-031): tabla local, sin sync. */
@Dao
interface MonthPlanDao {
    @Query("SELECT * FROM month_plans ORDER BY month")
    fun observeAll(): Flow<List<MonthPlanEntity>>

    @Query("SELECT * FROM month_plans WHERE month = :month")
    suspend fun get(month: YearMonth): MonthPlanEntity?

    @Upsert
    suspend fun upsert(plan: MonthPlanEntity)
}

/** «Lo mejor del día» (v7, D-031): tabla local, sin sync. Las filas vacías no se leen como nota. */
@Dao
interface DayNoteDao {
    @Query("SELECT * FROM day_notes WHERE best_of_day <> '' ORDER BY local_date")
    fun observeAll(): Flow<List<DayNoteEntity>>

    /** Incluye filas vacías: al volver a escribir se reutiliza la misma. */
    @Query("SELECT * FROM day_notes WHERE local_date = :date")
    suspend fun find(date: LocalDate): DayNoteEntity?

    @Upsert
    suspend fun upsert(note: DayNoteEntity)
}

/** Fechas marcadas en VIDA (v9, D-039): tabla local, sin sync. Las filas vacías son marcas borradas. */
@Dao
interface LifeMarkDao {
    @Query("SELECT * FROM life_marks WHERE label <> '' ORDER BY date, created_at")
    fun observeAll(): Flow<List<LifeMarkEntity>>

    /** Marcas vivas de [profileId] (para el tope de 100). */
    @Query("SELECT COUNT(*) FROM life_marks WHERE profile_id = :profileId AND label <> ''")
    suspend fun count(profileId: String): Int

    /** Incluye una marca borrada (etiqueta vacía). */
    @Query("SELECT * FROM life_marks WHERE id = :id")
    suspend fun find(id: String): LifeMarkEntity?

    @Upsert
    suspend fun upsert(mark: LifeMarkEntity)
}

/** Hitos (v8, D-034): tabla local, sin sync. Nunca se borra una fila: un hito es para toda la vida. */
@Dao
interface MilestoneDao {
    @Query("SELECT * FROM milestones ORDER BY achieved_on, id")
    fun observeAll(): Flow<List<MilestoneEntity>>

    @Query("SELECT * FROM milestones ORDER BY achieved_on, id")
    suspend fun getAll(): List<MilestoneEntity>

    /**
     * Escribe las filas que decide `milestonesToStore`: hitos nuevos o uno ya guardado con su primer
     * día adelantado (conserva `celebrated`). Siempre dentro de la transacción que las calculó.
     */
    @Upsert
    suspend fun upsert(milestones: List<MilestoneEntity>)

    @Query("UPDATE milestones SET celebrated = 1 WHERE id = :id")
    suspend fun markCelebrated(id: String)

    /** Si lo ya alcanzado por [profileId] está sembrado (D-034). */
    @Query("SELECT EXISTS(SELECT 1 FROM milestone_seeds WHERE profile_id = :profileId)")
    suspend fun isSeeded(profileId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markSeeded(seed: MilestoneSeedEntity)
}

/** Tareas sueltas (v10, D-041). Sincronizable: borrar es un tombstone, nunca `DELETE`. */
@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE is_deleted = 0 ORDER BY created_at, id")
    fun observeActive(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id AND is_deleted = 0")
    suspend fun get(id: String): TaskEntity?

    /** Tareas abiertas de [profileId] (para el tope de `TASKS_OPEN_MAX`). */
    @Query("SELECT COUNT(*) FROM tasks WHERE profile_id = :profileId AND is_deleted = 0 AND completed_on IS NULL")
    suspend fun countOpen(profileId: String): Int

    @Upsert
    suspend fun upsert(task: TaskEntity)

    /** La fila [id] aunque esté borrada (sincronización, D-044). */
    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getAny(id: String): TaskEntity?

    /** Cambios locales sin subir, borrados incluidos (D-044). */
    @Query("SELECT * FROM tasks WHERE profile_id = :profileId AND sync_status = 'PENDING' ORDER BY updated_at, id")
    suspend fun pending(profileId: String): List<TaskEntity>
}
