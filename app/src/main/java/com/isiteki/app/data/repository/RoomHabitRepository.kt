package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.HabitScheduleEntity
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.rules.reschedule
import com.isiteki.app.domain.rules.scheduleId
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.DayOfWeek

// Implementación Room. Las reglas las decide `domain`; aquí solo se aplican dentro de
// transacciones y se traducen a filas con columnas de sync (D-001).

class RoomHabitRepository(
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : HabitRepository {

    override fun observeHabits(): Flow<List<HabitWithSchedules>> =
        combine(habitDao.observeAll(), scheduleDao.observeAll(), ::combineHabits)

    override suspend fun archive(habitId: String): HabitWriteResult = tx.inTransaction {
        val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
        if (habit.archivedOn != null) return@inTransaction HabitWriteResult.AlreadyArchived
        val now = dates.nowMillis()
        habitDao.upsert(habit.copy(archivedOn = dates.currentDate(), sync = habit.sync.touched(now)))
        HabitWriteResult.Ok
    }

    override suspend fun reschedule(habitId: String, days: Set<DayOfWeek>): HabitWriteResult {
        if (days.isEmpty()) return HabitWriteResult.Invalid
        return tx.inTransaction {
            val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
            if (habit.archivedOn != null) return@inTransaction HabitWriteResult.AlreadyArchived
            val today = dates.currentDate()
            val now = dates.nowMillis()
            val stored = scheduleDao.getForHabit(habitId)
            // La regla vive en `domain` (D-002): aquí solo se persiste la versión de hoy que devuelve.
            val version = reschedule(stored.map { it.toDomain() }, habitId, days, today)
                .single { it.effectiveFrom == today }
            val existing = stored.firstOrNull { it.effectiveFrom == today }
            scheduleDao.upsert(
                HabitScheduleEntity(
                    id = scheduleId(habitId, today),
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
