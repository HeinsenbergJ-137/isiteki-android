package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitEntity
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
import com.isiteki.app.domain.rules.firstEditableDate
import com.isiteki.app.domain.rules.habitAfterEdit
import com.isiteki.app.domain.rules.isValidCadence
import com.isiteki.app.domain.rules.reschedule
import com.isiteki.app.domain.rules.scheduleOn
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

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
        // Nunca con efecto sobre un día ya cerrado por una revisión (D-003).
        val from = editableFrom()
        // Un archivo futuro (`FUERA` del mes que viene) aún no vale: se puede adelantar (D-031).
        if (habit.isArchivedBy(from)) return@inTransaction HabitWriteResult.AlreadyArchived
        habitDao.upsert(habit.copy(archivedOn = from, sync = habit.sync.touched(dates.nowMillis())))
        HabitWriteResult.Ok
    }

    override suspend fun reschedule(habitId: String, cadence: Cadence): HabitWriteResult {
        if (!isValidCadence(cadence)) return HabitWriteResult.Invalid(setOf(HabitDraftError.INVALID_CADENCE))
        return tx.inTransaction {
            val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
            val from = editableFrom()
            if (habit.isArchivedBy(from)) return@inTransaction HabitWriteResult.AlreadyArchived
            writeCadence(habitId, cadence, maxOf(from, habit.createdOn))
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
                today = editableFrom(),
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
            val from = editableFrom()
            if (habit.isArchivedBy(from)) return@inTransaction HabitWriteResult.AlreadyArchived
            // Solo cambian los campos editados; si estaban pendientes, gana esta edición (D-031).
            val edited = habitAfterEdit(habit.toDomain(), draft, dates.currentDate())
            habitDao.upsert(habit.withValues(edited, dates.nowMillis()))
            // Con alta futura, la versión nueva empieza en su alta: si no, la original la taparía.
            val at = maxOf(from, habit.createdOn)
            val current = scheduleOn(scheduleDao.getForHabit(habitId).map { it.toDomain() }, at)
            if (current?.cadence != draft.cadence) writeCadence(habitId, draft.cadence, at)
            HabitWriteResult.Ok
        }
    }

    override suspend fun setAlarm(habitId: String, alarm: Boolean): HabitWriteResult = tx.inTransaction {
        val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
        if (habit.isArchivedBy(editableFrom())) return@inTransaction HabitWriteResult.AlreadyArchived
        if (habit.alarm != alarm) habitDao.upsert(habit.copy(alarm = alarm, sync = habit.sync.touched(dates.nowMillis())))
        HabitWriteResult.Ok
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

    /** Primer día editable: hoy, o el siguiente al último cerrado por una revisión (D-003). */
    private suspend fun editableFrom(): LocalDate = firstEditableDate(dates.currentDate(), lastReviewedDate(profileDao, reviewDao))

    /** Nueva versión de programación con [cadence] desde [from] (D-002). */
    private suspend fun writeCadence(habitId: String, cadence: Cadence, from: LocalDate) {
        val stored = scheduleDao.getForHabit(habitId)
        // La regla vive en `domain` (D-002): aquí solo se persiste la versión nueva que devuelve.
        val version = reschedule(stored.map { it.toDomain() }, habitId, cadence, from).single { it.effectiveFrom == from }
        upsertSchedule(scheduleDao, habitId, version.effectiveFrom, version.cadence, dates.nowMillis())
    }

    /** Si el archivo de la fila ya vale en [date] (uno futuro aún no). */
    private fun HabitEntity.isArchivedBy(date: LocalDate): Boolean = archivedOn?.let { it <= date } == true
}
