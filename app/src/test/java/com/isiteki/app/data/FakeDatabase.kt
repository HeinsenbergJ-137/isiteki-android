package com.isiteki.app.data

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitEntity
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitLogEntity
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.HabitScheduleEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.MorningReviewEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.repository.RoomHabitLogRepository
import com.isiteki.app.data.repository.RoomHabitRepository
import com.isiteki.app.data.repository.RoomMorningReviewRepository
import com.isiteki.app.data.repository.RoomProfileRepository
import com.isiteki.app.domain.repository.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

/**
 * Reloj falso. Separa el reloj real ([clock]) del día publicado en pantalla ([today]), como el
 * proveedor real, que solo publica en su refresco periódico o al leer el reloj.
 */
class FakeDateProvider(start: LocalDate) : DateProvider {
    private val _today = MutableStateFlow(start)
    override val today: StateFlow<LocalDate> = _today
    private var clock: LocalDate = start
    var millis = 1_000L

    /** Cambia el reloj y lo publica (refresco inmediato). */
    fun set(date: LocalDate) {
        clock = date
        _today.value = date
    }

    /** Cambia solo el reloj: la pantalla aún muestra el día anterior (p. ej., 00:00:05). */
    fun advanceClockOnly(date: LocalDate) {
        clock = date
    }

    /** Como el real: lee el reloj y publica el resultado. */
    override fun currentDate(): LocalDate = clock.also { _today.value = it }
    override fun nowMillis(): Long = ++millis
}

/**
 * Base de datos en memoria con las mismas restricciones que Room que importan aquí
 * (clave primaria, filtros de tombstone) y transacciones con rollback real: si el bloque
 * lanza, todas las tablas vuelven a su estado anterior.
 */
class FakeDatabase {
    val profiles = MutableStateFlow<Map<String, ProfileEntity>>(emptyMap())
    val habits = MutableStateFlow<Map<String, HabitEntity>>(emptyMap())
    val schedules = MutableStateFlow<Map<String, HabitScheduleEntity>>(emptyMap())
    val logs = MutableStateFlow<Map<String, HabitLogEntity>>(emptyMap())
    val reviews = MutableStateFlow<Map<String, MorningReviewEntity>>(emptyMap())

    /** Si es `true`, la siguiente escritura de revisión lanza (simula un fallo a mitad de transacción). */
    var failNextReviewWrite = false

    var transactions = 0
        private set

    val tx = object : TransactionRunner {
        override suspend fun <R> inTransaction(block: suspend () -> R): R {
            transactions++
            val snapshot = listOf(profiles.value, habits.value, schedules.value, logs.value, reviews.value)
            return try {
                block()
            } catch (e: Throwable) {
                @Suppress("UNCHECKED_CAST")
                run {
                    profiles.value = snapshot[0] as Map<String, ProfileEntity>
                    habits.value = snapshot[1] as Map<String, HabitEntity>
                    schedules.value = snapshot[2] as Map<String, HabitScheduleEntity>
                    logs.value = snapshot[3] as Map<String, HabitLogEntity>
                    reviews.value = snapshot[4] as Map<String, MorningReviewEntity>
                }
                throw e
            }
        }
    }

    val profileDao = object : ProfileDao {
        private fun first() = profiles.value.values.filter { !it.sync.isDeleted }.minByOrNull { it.sync.createdAt }
        override fun observe(): Flow<ProfileEntity?> = profiles.map { first() }
        override suspend fun get(): ProfileEntity? = first()
        override suspend fun insert(profile: ProfileEntity) {
            check(profile.id !in profiles.value) { "PK duplicada" }
            profiles.value += profile.id to profile
        }
    }

    val habitDao = object : HabitDao {
        private fun active() = habits.value.values.filter { !it.sync.isDeleted }.sortedWith(compareBy({ it.sortOrder }, { it.title }))
        override fun observeAll(): Flow<List<HabitEntity>> = habits.map { active() }
        override suspend fun getAll(): List<HabitEntity> = active()
        override suspend fun get(id: String): HabitEntity? = habits.value[id]?.takeIf { !it.sync.isDeleted }
        override suspend fun upsert(habit: HabitEntity) {
            habits.value += habit.id to habit
        }
    }

    val scheduleDao = object : HabitScheduleDao {
        private fun active() = schedules.value.values.filter {
            !it.sync.isDeleted
        }.sortedWith(compareBy({ it.habitId }, { it.effectiveFrom }))
        override fun observeAll(): Flow<List<HabitScheduleEntity>> = schedules.map { active() }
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
            logs.map { m -> m.values.filter { !it.sync.isDeleted }.sortedBy { it.localDate } }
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

    val reviewDao = object : MorningReviewDao {
        override fun observeAll(): Flow<List<MorningReviewEntity>> =
            reviews.map { m -> m.values.filter { !it.sync.isDeleted }.sortedBy { it.localDate } }
        override suspend fun find(profileId: String, date: LocalDate) =
            reviews.value.values.firstOrNull { it.profileId == profileId && it.localDate == date }
        override suspend fun upsert(review: MorningReviewEntity) {
            if (failNextReviewWrite) {
                failNextReviewWrite = false
                error("Fallo simulado de disco")
            }
            reviews.value += review.id to review
        }
    }

    fun activeLogs() = logs.value.values.filter { !it.sync.isDeleted }

    fun repositories(dates: DateProvider) = Repos(
        profile = RoomProfileRepository(profileDao, habitDao, scheduleDao, tx, dates),
        habit = RoomHabitRepository(habitDao, scheduleDao, tx, dates),
        log = RoomHabitLogRepository(profileDao, habitDao, scheduleDao, logDao, reviewDao, tx, dates),
        review = RoomMorningReviewRepository(profileDao, habitDao, scheduleDao, logDao, reviewDao, tx, dates),
    )

    data class Repos(
        val profile: RoomProfileRepository,
        val habit: RoomHabitRepository,
        val log: RoomHabitLogRepository,
        val review: RoomMorningReviewRepository,
    )
}
