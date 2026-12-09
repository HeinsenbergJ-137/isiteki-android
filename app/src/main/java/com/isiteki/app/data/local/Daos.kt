package com.isiteki.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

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
