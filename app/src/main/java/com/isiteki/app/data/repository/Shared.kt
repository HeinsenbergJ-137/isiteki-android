package com.isiteki.app.data.repository

import com.isiteki.app.data.local.DayNoteDao
import com.isiteki.app.data.local.DayNoteEntity
import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitDayPlanDao
import com.isiteki.app.data.local.HabitDayPlanEntity
import com.isiteki.app.data.local.HabitEntity
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitLogEntity
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.HabitScheduleEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.MorningReviewEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.toColumns
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.dayPlanId
import com.isiteki.app.domain.rules.effectiveMinutes
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.logId
import com.isiteki.app.domain.rules.normalizeBestOfDay
import com.isiteki.app.domain.rules.normalizeTitle
import com.isiteki.app.domain.rules.planAfterLog
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.scheduleId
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
 * (id determinista): marcar, desmarcar y volver a marcar nunca duplica tiempo. Los minutos y el
 * área se congelan al marcar con los valores del hábito **en [date]** (`habitOn`, D-031: un cambio
 * del día 1 no toca un registro del 31, ni falta en uno del 1) y, encima, los minutos del plan de ese
 * día si tiene (`effectiveMinutes`, D-028). Si el hábito estaba quitado de ese día, su plan vuelve en la misma
 * transacción (`planAfterLog`). Debe llamarse dentro de una transacción.
 *
 * @return los minutos congelados si esta llamada creó el registro; `null` si no lo creó (ya estaba
 * registrado, o se desmarcaba).
 */
internal suspend fun writeLog(
    logDao: HabitLogDao,
    planDao: HabitDayPlanDao,
    item: HabitWithSchedules,
    date: LocalDate,
    done: Boolean,
    fromReview: Boolean,
    now: Long,
): Int? {
    val existing = logDao.find(item.habit.id, date)
    when {
        done && (existing == null || existing.sync.isDeleted) -> {
            val plan = planDao.find(item.habit.id, date)?.takeIf { !it.sync.isDeleted }?.toDomain()
            val habit = habitOn(item.habit, date)
            val minutes = effectiveMinutes(habit, plan)
            logDao.upsert(
                HabitLogEntity(
                    id = logId(item.habit.id, date),
                    habitId = item.habit.id,
                    localDate = date,
                    minutes = minutes,
                    areaAtLog = habit.area,
                    loggedFromReview = fromReview,
                    sync = existing?.sync?.touched(now, deleted = false) ?: SyncColumns.new(now),
                ),
            )
            planAfterLog(plan)?.let { writePlan(planDao, it, now) }
            return minutes
        }
        !done && existing != null && !existing.sync.isDeleted ->
            logDao.upsert(existing.copy(sync = existing.sync.touched(now, deleted = true)))
        else -> Unit // Ya estaba así: no se toca la fila.
    }
    return null
}

/** Escribe el plan de (hábito, día) reutilizando siempre la misma fila (id determinista, D-028). */
internal suspend fun writePlan(planDao: HabitDayPlanDao, plan: DayPlan, now: Long) {
    val existing = planDao.find(plan.habitId, plan.localDate)
    planDao.upsert(
        HabitDayPlanEntity(
            id = dayPlanId(plan.habitId, plan.localDate),
            habitId = plan.habitId,
            localDate = plan.localDate,
            startTime = plan.startTime,
            clearTime = plan.clearTime,
            minutes = plan.minutes,
            skipped = plan.skipped,
            sync = existing?.sync?.touched(now, deleted = false) ?: SyncColumns.new(now),
        ),
    )
}

/** Escribe (o sustituye) la versión de programación de [habitId] con fecha efectiva [from]. */
internal suspend fun upsertSchedule(
    scheduleDao: HabitScheduleDao,
    habitId: String,
    from: LocalDate,
    cadence: Cadence,
    now: Long,
) {
    val existing = scheduleDao.getForHabit(habitId).firstOrNull { it.effectiveFrom == from }
    val (days, times) = cadence.toColumns()
    scheduleDao.upsert(
        HabitScheduleEntity(
            id = scheduleId(habitId, from),
            habitId = habitId,
            effectiveFrom = from,
            daysOfWeek = days,
            timesPerWeek = times,
            sync = existing?.sync?.touched(now) ?: SyncColumns.new(now),
        ),
    )
}

/** Crea un hábito y su primera versión de programación desde [today]. Devuelve su id. */
internal suspend fun insertHabit(
    habitDao: HabitDao,
    scheduleDao: HabitScheduleDao,
    profileId: String,
    draft: HabitDraft,
    templateKey: String?,
    sortOrder: Int,
    today: LocalDate,
    now: Long,
    habitId: String = randomId(),
): String {
    habitDao.upsert(
        HabitEntity(
            id = habitId,
            profileId = profileId,
            title = normalizeTitle(draft.name),
            area = draft.area,
            type = draft.type,
            minutes = draft.minutes,
            templateKey = templateKey,
            sortOrder = sortOrder,
            createdOn = today,
            archivedOn = null,
            startTime = draft.startTime,
            sync = SyncColumns.new(now),
        ),
    )
    upsertSchedule(scheduleDao, habitId, today, draft.cadence, now)
    return habitId
}

/**
 * Escribe «lo mejor del día» de [date] normalizado (`normalizeBestOfDay`). Vacío o `null` deja la fila
 * vacía si existía (nunca `DELETE`) y no crea ninguna si no. Debe llamarse dentro de una transacción.
 */
internal suspend fun writeDayNote(dayNoteDao: DayNoteDao, date: LocalDate, text: String?) {
    val value = normalizeBestOfDay(text)
    val existing = dayNoteDao.find(date)
    if (value == null && existing == null) return
    if (existing?.bestOfDay == (value ?: "")) return
    dayNoteDao.upsert(DayNoteEntity(date, value ?: ""))
}
