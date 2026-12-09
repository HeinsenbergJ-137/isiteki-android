package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitDraftError
import com.isiteki.app.domain.rules.duePendingChanges
import com.isiteki.app.domain.rules.firstEditableDate
import com.isiteki.app.domain.rules.isValidCadence
import com.isiteki.app.domain.rules.normalizeTitle
import com.isiteki.app.domain.rules.reschedule
import com.isiteki.app.domain.rules.scheduleOn
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

    override suspend fun reschedule(habitId: String, cadence: Cadence): HabitWriteResult {
        if (!isValidCadence(cadence)) return HabitWriteResult.Invalid(setOf(HabitDraftError.INVALID_CADENCE))
        return tx.inTransaction {
            val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
            if (habit.archivedOn != null) return@inTransaction HabitWriteResult.AlreadyArchived
            writeCadence(habitId, cadence)
            HabitWriteResult.Ok
        }
    }

    override suspend fun create(draft: HabitDraft): HabitWriteResult {
        val errors = validateHabitDraft(draft)
        if (errors.isNotEmpty()) return HabitWriteResult.Invalid(errors)
        return tx.inTransaction {
            val profile = profileDao.get() ?: return@inTransaction HabitWriteResult.NoProfile
            insertHabit(
                habitDao = habitDao,
                scheduleDao = scheduleDao,
                profileId = profile.id,
                draft = draft,
                templateKey = null,
                sortOrder = (habitDao.maxSortOrder() ?: -1) + 1,
                // Alta desde el primer día editable: un día ya cerrado por la revisión no gana
                // obligaciones nuevas aunque el reloj haya vuelto a él (D-003).
                today = firstEditableDate(dates.currentDate(), lastReviewedDate(profileDao, reviewDao)),
                now = dates.nowMillis(),
            )
            HabitWriteResult.Ok
        }
    }

    override suspend fun update(habitId: String, draft: HabitDraft): HabitWriteResult {
        val errors = validateHabitDraft(draft)
        if (errors.isNotEmpty()) return HabitWriteResult.Invalid(errors)
        return tx.inTransaction {
            val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
            if (habit.archivedOn != null) return@inTransaction HabitWriteResult.AlreadyArchived
            val now = dates.nowMillis()
            habitDao.upsert(
                habit.copy(
                    title = normalizeTitle(draft.name),
                    area = draft.area,
                    type = draft.type,
                    minutes = draft.minutes,
                    startTime = draft.startTime,
                    sync = habit.sync.touched(now),
                ),
            )
            val today = dates.currentDate()
            val current = scheduleOn(scheduleDao.getForHabit(habitId).map { it.toDomain() }, maxOf(today, habit.createdOn))
            if (current?.cadence != draft.cadence) writeCadence(habitId, draft.cadence)
            HabitWriteResult.Ok
        }
    }

    override suspend fun reorder(habitIds: List<String>): HabitWriteResult = tx.inTransaction {
        val all = habitDao.getAll()
        if (habitIds.any { id -> all.none { it.id == id } }) return@inTransaction HabitWriteResult.UnknownHabit
        val ordered = habitIds.mapNotNull { id -> all.firstOrNull { it.id == id } } + all.filter { it.id !in habitIds }
        val now = dates.nowMillis()
        ordered.forEachIndexed { index, habit ->
            if (habit.sortOrder != index) habitDao.upsert(habit.copy(sortOrder = index, sync = habit.sync.touched(now)))
        }
        HabitWriteResult.Ok
    }

    override suspend fun applyDuePendingChanges(): Int = tx.inTransaction {
        val rows = habitDao.getAll().associateBy { it.id }
        // Qué vale ya lo decide `domain` (D-031); aquí solo se guardan los hábitos que cambian.
        val due = duePendingChanges(rows.values.map { it.toDomain() }, dates.currentDate())
        val now = dates.nowMillis()
        due.forEach { habit -> habitDao.upsert(rows.getValue(habit.id).withValues(habit, now)) }
        due.size
    }

    /** Nueva versión de programación con [cadence], desde el primer día editable (D-002, D-003). */
    private suspend fun writeCadence(habitId: String, cadence: Cadence) {
        val from = firstEditableDate(dates.currentDate(), lastReviewedDate(profileDao, reviewDao))
        val stored = scheduleDao.getForHabit(habitId)
        // La regla vive en `domain` (D-002): aquí solo se persiste la versión nueva que devuelve.
        val version = reschedule(stored.map { it.toDomain() }, habitId, cadence, from).single { it.effectiveFrom == from }
        upsertSchedule(scheduleDao, habitId, version.effectiveFrom, version.cadence, dates.nowMillis())
    }
}
