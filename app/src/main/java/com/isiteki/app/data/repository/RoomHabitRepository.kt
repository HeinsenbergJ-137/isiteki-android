package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.HabitScheduleEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.rules.firstEditableDate
import com.isiteki.app.domain.rules.reschedule
import com.isiteki.app.domain.rules.scheduleId
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DayOfWeek

// Implementación Room. Las reglas las decide `domain`; aquí solo se aplican dentro de
// transacciones y se traducen a filas con columnas de sync (D-001).

class RoomHabitRepository(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val reviewDao: MorningReviewDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : HabitRepository {

    override fun observeHabits(): Flow<List<HabitWithSchedules>> =
        habitDao.observeWithSchedules().map { rows -> rows.map { it.toDomain() } }

    override suspend fun archive(habitId: String): HabitWriteResult = tx.inTransaction {
        val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
        if (habit.archivedOn != null) return@inTransaction HabitWriteResult.AlreadyArchived
        val now = dates.nowMillis()
        // Nunca con efecto sobre un día ya cerrado por una revisión (D-003).
        val from = firstEditableDate(dates.currentDate(), lastReviewedDate(profileDao, reviewDao))
        habitDao.upsert(habit.copy(archivedOn = from, sync = habit.sync.touched(now)))
        HabitWriteResult.Ok
    }

    override suspend fun reschedule(habitId: String, days: Set<DayOfWeek>): HabitWriteResult {
        if (days.isEmpty()) return HabitWriteResult.Invalid
        return tx.inTransaction {
            val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
            if (habit.archivedOn != null) return@inTransaction HabitWriteResult.AlreadyArchived
            // Nunca con efecto sobre un día ya cerrado por una revisión (D-003).
            val from = firstEditableDate(dates.currentDate(), lastReviewedDate(profileDao, reviewDao))
            val now = dates.nowMillis()
            val stored = scheduleDao.getForHabit(habitId)
            // La regla vive en `domain` (D-002): aquí solo se persiste la versión nueva que devuelve.
            val version = reschedule(stored.map { it.toDomain() }, habitId, days, from)
                .single { it.effectiveFrom == from }
            val existing = stored.firstOrNull { it.effectiveFrom == from }
            scheduleDao.upsert(
                HabitScheduleEntity(
                    id = scheduleId(habitId, from),
                    habitId = version.habitId,
                    effectiveFrom = version.effectiveFrom,
                    daysOfWeek = version.daysOfWeek,
                    sync = existing?.sync?.touched(now) ?: SyncColumns.new(now),
                ),
            )
            HabitWriteResult.Ok
        }
    }
}
