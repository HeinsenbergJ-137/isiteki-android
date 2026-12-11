package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.MonthPlanDao
import com.isiteki.app.data.local.MonthPlanEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.repository.MonthPlanRepository
import com.isiteki.app.domain.repository.MonthPlanResult
import com.isiteki.app.domain.repository.MonthPrepSnapshot
import com.isiteki.app.domain.rules.MonthPlanChanges
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.MonthPrepError
import com.isiteki.app.domain.rules.PrepVersion
import com.isiteki.app.domain.rules.canLead
import com.isiteki.app.domain.rules.isMonthPlanEditable
import com.isiteki.app.domain.rules.isRetryAfterClosing
import com.isiteki.app.domain.rules.isValidMantra
import com.isiteki.app.domain.rules.monthPlanChanges
import com.isiteki.app.domain.rules.planWithGoalDone
import com.isiteki.app.domain.rules.planWithLead
import com.isiteki.app.domain.rules.planWithMantra
import com.isiteki.app.domain.rules.planWithReflection
import com.isiteki.app.domain.rules.prepVersionCheck
import com.isiteki.app.domain.rules.preparedPlan
import com.isiteki.app.domain.rules.reflectionMonth
import com.isiteki.app.domain.rules.validateMonthPrep
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth

// Implementación Room del plan del mes (D-031). Qué cambia lo decide `domain` (MonthPlanRules); aquí
// solo se aplica dentro de una transacción. `month_plans` es local: sin columnas de sync.

class RoomMonthPlanRepository(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val reviewDao: MorningReviewDao,
    private val monthPlanDao: MonthPlanDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : MonthPlanRepository {

    override fun observePlans(): Flow<List<MonthPlan>> = monthPlanDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun loadPrepSnapshot(month: YearMonth): MonthPrepSnapshot = tx.inTransaction {
        val today = dates.currentDate()
        MonthPrepSnapshot(
            today = today,
            habits = combineHabits(habitDao.getAll(), scheduleDao.getAll()),
            lastReviewed = lastReviewedDate(profileDao, reviewDao),
            plan = monthPlanDao.get(month)?.toDomain(),
            currentPlan = monthPlanDao.get(today.yearMonth)?.toDomain(),
        )
    }

    override suspend fun setMantra(month: YearMonth, mantra: String?): MonthPlanResult = tx.inTransaction {
        if (!isMonthPlanEditable(month, dates.currentDate())) return@inTransaction MonthPlanResult.NotEditable
        if (!isValidMantra(mantra)) return@inTransaction MonthPlanResult.Invalid(setOf(MonthPrepError.MANTRA_TOO_LONG))
        monthPlanDao.upsert(MonthPlanEntity.of(planWithMantra(monthPlanDao.get(month)?.toDomain(), month, mantra)))
        MonthPlanResult.Ok
    }

    override suspend fun setLead(month: YearMonth, habitId: String?): MonthPlanResult = tx.inTransaction {
        if (profileDao.get() == null) return@inTransaction MonthPlanResult.NoProfile
        val today = dates.currentDate()
        if (!isMonthPlanEditable(month, today)) return@inTransaction MonthPlanResult.NotEditable
        val current = monthPlanDao.get(month)?.toDomain()
        // Nada que cambiar (p. ej., quitar sin protagonista): sin escritura (Codex 8.2, hallazgo 11).
        if (current?.leadHabitId == habitId) return@inTransaction MonthPlanResult.Ok
        if (habitId != null) {
            val item = combineHabits(habitDao.getAll(), scheduleDao.getAll()).firstOrNull { it.habit.id == habitId }
            if (item == null || !canLead(item, month, today)) {
                return@inTransaction MonthPlanResult.Invalid(setOf(MonthPrepError.UNKNOWN_LEAD))
            }
        }
        monthPlanDao.upsert(MonthPlanEntity.of(planWithLead(current, month, habitId)))
        MonthPlanResult.Ok
    }

    override suspend fun setGoalDone(month: YearMonth, slot: Int, done: Boolean): MonthPlanResult = tx.inTransaction {
        if (!isMonthPlanEditable(month, dates.currentDate())) return@inTransaction MonthPlanResult.NotEditable
        val plan = planWithGoalDone(monthPlanDao.get(month)?.toDomain(), slot, done)
            ?: return@inTransaction MonthPlanResult.UnknownGoal
        monthPlanDao.upsert(MonthPlanEntity.of(plan))
        MonthPlanResult.Ok
    }

    override suspend fun prepare(prep: MonthPrep): MonthPlanResult = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction MonthPlanResult.NoProfile
        // Revalidación con el hoy vigente AHORA, no con el de cuando se abrió la pantalla.
        val today = dates.currentDate()
        val lastReviewed = lastReviewedDate(profileDao, reviewDao)
        val existing = combineHabits(habitDao.getAll(), scheduleDao.getAll())
        val current = monthPlanDao.get(prep.month)?.toDomain()
        val errors = validateMonthPrep(prep, existing, today, lastReviewed)
        if (errors.isNotEmpty()) {
            // Guardado el 31 y reenviado el 1: si es el mismo LISTO, ya está hecho (Codex 8.2, hallazgo 2).
            val closed = prep.closing?.let { monthPlanDao.get(it)?.toDomain() }
            val retry = errors == setOf(MonthPrepError.REFLECTION_NOT_ALLOWED) &&
                isRetryAfterClosing(prep, current, existing, today, lastReviewed, closed)
            return@inTransaction if (retry) MonthPlanResult.Ok else MonthPlanResult.Invalid(errors)
        }
        val changes = monthPlanChanges(prep, existing, today, lastReviewed)
        val endingMonth = reflectionMonth(prep.month, today)
        val ending = endingMonth?.let { monthPlanDao.get(it)?.toDomain() }
        // Un reintento de un LISTO ya guardado no escribe nada; un formulario caducado, tampoco.
        when (prepVersionCheck(prep, current, changes, existing, ending)) {
            PrepVersion.RETRY -> return@inTransaction MonthPlanResult.Ok
            PrepVersion.STALE -> return@inTransaction MonthPlanResult.Invalid(setOf(MonthPrepError.STALE))
            PrepVersion.FRESH -> Unit
        }
        val now = dates.nowMillis()
        writeHabitChanges(profile.id, changes, now)
        monthPlanDao.upsert(MonthPlanEntity.of(preparedPlan(current, prep, now)))
        // La reflexión va al mes que se cierra. `SALTAR` (null) no toca nada; una vacía borra la guardada
        // (Codex 8.2, hallazgo 4) y, si no había, no crea fila.
        val reflection = prep.reflection
        if (reflection != null && endingMonth != null && (!reflection.isEmpty || ending?.reflection != null)) {
            monthPlanDao.upsert(MonthPlanEntity.of(planWithReflection(ending, endingMonth, reflection)))
        }
        MonthPlanResult.Ok
    }

    /** Persiste el plan que devuelve `monthPlanChanges`: altas al final del orden, cambios y versiones. */
    private suspend fun writeHabitChanges(profileId: String, changes: MonthPlanChanges, now: Long) {
        var order = habitDao.maxSortOrder() ?: -1
        changes.created.forEach {
            order += 1
            insertHabit(
                habitDao,
                scheduleDao,
                profileId,
                it.draft,
                templateKey = null,
                sortOrder = order,
                today = it.createdOn,
                now = now,
                habitId = it.id,
            )
        }
        changes.updated.forEach { habit -> habitDao.get(habit.id)?.let { habitDao.upsert(it.withValues(habit, now)) } }
        changes.schedules.forEach { upsertSchedule(scheduleDao, it.habitId, it.effectiveFrom, it.cadence, now) }
    }
}
