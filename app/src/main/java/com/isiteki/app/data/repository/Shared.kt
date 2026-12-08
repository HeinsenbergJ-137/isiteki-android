package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitEntity
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitLogEntity
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.HabitScheduleEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.MorningReviewEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.rules.logId
import com.isiteki.app.domain.rules.xpFor
import kotlinx.datetime.LocalDate

// Ayudantes compartidos por las implementaciones Room de los repositorios. Las reglas las decide
// `domain`; aquí solo se aplican dentro de transacciones y se traducen a filas con columnas de
// sync (D-001).

internal fun combineHabits(habits: List<HabitEntity>, schedules: List<HabitScheduleEntity>): List<HabitWithSchedules> {
    val byHabit = schedules.groupBy { it.habitId }
    return habits.map { h -> HabitWithSchedules(h.toDomain(), byHabit[h.id].orEmpty().map { it.toDomain() }) }
}

internal suspend fun loadHabit(habitDao: HabitDao, scheduleDao: HabitScheduleDao, id: String): HabitWithSchedules? {
    val habit = habitDao.get(id) ?: return null
    return HabitWithSchedules(habit.toDomain(), scheduleDao.getForHabit(id).map { it.toDomain() })
}

/** Si la fila es una revisión confirmada: un tombstone no cierra el día. */
internal fun MorningReviewEntity?.isConfirmed(): Boolean = this != null && !sync.isDeleted

/**
 * Días cerrados por una revisión confirmada que importan para escribir en [date]: `{date}` o nada.
 * Alimenta `checkLog` / `isDayOpen` (D-003).
 */
internal suspend fun reviewedDates(profileDao: ProfileDao, reviewDao: MorningReviewDao, date: LocalDate): Set<LocalDate> {
    val profile = profileDao.get() ?: return emptySet()
    return if (reviewDao.find(profile.id, date).isConfirmed()) setOf(date) else emptySet()
}

/** Último día cerrado por una revisión confirmada, o `null`. Alimenta `firstEditableDate` (D-003). */
internal suspend fun lastReviewedDate(profileDao: ProfileDao, reviewDao: MorningReviewDao): LocalDate? {
    val profile = profileDao.get() ?: return null
    return reviewDao.latestConfirmedDate(profile.id)
}

/**
 * Escribe (o tumba) el registro de un hábito en un día reutilizando siempre la misma fila
 * (id determinista): marcar, desmarcar y volver a marcar nunca duplica XP.
 */
internal suspend fun writeLog(
    logDao: HabitLogDao,
    item: HabitWithSchedules,
    date: LocalDate,
    done: Boolean,
    fromReview: Boolean,
    now: Long,
) {
    val existing = logDao.find(item.habit.id, date)
    when {
        done && (existing == null || existing.sync.isDeleted) -> logDao.upsert(
            HabitLogEntity(
                id = logId(item.habit.id, date),
                habitId = item.habit.id,
                localDate = date,
                xpAwarded = xpFor(item.habit.type),
                areaAtLog = item.habit.area,
                loggedFromReview = fromReview,
                sync = existing?.sync?.touched(now, deleted = false) ?: SyncColumns.new(now),
            ),
        )
        !done && existing != null && !existing.sync.isDeleted ->
            logDao.upsert(existing.copy(sync = existing.sync.touched(now, deleted = true)))
        else -> Unit // Ya estaba así: no se toca la fila.
    }
}
