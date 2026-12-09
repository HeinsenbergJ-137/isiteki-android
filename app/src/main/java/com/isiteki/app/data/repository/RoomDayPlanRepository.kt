package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitDayPlanDao
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.PlanResult
import com.isiteki.app.domain.repository.SnoozeResult
import com.isiteki.app.domain.rules.PlanCheck
import com.isiteki.app.domain.rules.SnoozeCheck
import com.isiteki.app.domain.rules.checkPlan
import com.isiteki.app.domain.rules.effectiveTime
import com.isiteki.app.domain.rules.on
import com.isiteki.app.domain.rules.snoozeCheck
import com.isiteki.app.domain.rules.snoozePlan
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Implementación Room. Las reglas las decide `domain` (`PlanRules.kt`, D-028); aquí solo se aplican
// dentro de transacciones y se traducen a filas con columnas de sync (D-001).

class RoomDayPlanRepository(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val logDao: HabitLogDao,
    private val reviewDao: MorningReviewDao,
    private val planDao: HabitDayPlanDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : DayPlanRepository {

    override fun observePlans(): Flow<List<DayPlan>> =
        planDao.observeActive().map { list -> list.map { it.toDomain() } }

    override suspend fun save(plan: DayPlan): PlanResult = saveAll(listOf(plan))

    override suspend fun saveAll(plans: List<DayPlan>): PlanResult = try {
        tx.inTransaction {
            // Primero se valida todo con el hoy vigente AHORA; un rechazo no escribe nada.
            firstRejection(plans)?.let { return@inTransaction it }
            val now = dates.nowMillis()
            plans.forEach { writePlan(planDao, it, now) }
            // Y otra vez al terminar: si la medianoche cae a mitad del lote, se deshace entero.
            firstRejection(plans)?.let { throw PlanWindowClosed(it) }
            PlanResult.Ok
        }
    } catch (e: PlanWindowClosed) {
        e.result
    }

    override suspend fun snooze(habitId: String, date: LocalDate, now: LocalTime): SnoozeResult = tx.inTransaction {
        // Con los valores del hábito ese día (D-031): un pendiente que empieza hoy ya cuenta.
        val item = loadHabit(habitDao, scheduleDao, habitId)?.on(date) ?: return@inTransaction SnoozeResult.UnknownHabit
        val current = planDao.find(habitId, date)?.takeIf { !it.sync.isDeleted }?.toDomain()
        val logged = logDao.find(habitId, date)?.let { !it.sync.isDeleted } == true
        val allowed = snoozeCheck(item, current, logged, now)
        if (allowed != SnoozeCheck.OK) return@inTransaction SnoozeResult.Refused(allowed)
        val plan = requireNotNull(snoozePlan(item, current, date, now))
        when (val rejected = firstRejection(listOf(plan))) {
            is PlanResult.Rejected -> return@inTransaction SnoozeResult.Rejected(rejected.reason)
            is PlanResult.UnknownHabit -> return@inTransaction SnoozeResult.UnknownHabit
            else -> Unit
        }
        writePlan(planDao, plan, dates.nowMillis())
        SnoozeResult.Ok(requireNotNull(effectiveTime(item.habit, plan)))
    }

    /**
     * Primer rechazo de [plans] con el reloj de este momento, o `null` si todos valen: ventana de hoy
     * y mañana, cierre por una revisión confirmada (D-003) y no quitar un hábito ya registrado.
     */
    private suspend fun firstRejection(plans: List<DayPlan>): PlanResult? {
        val today = dates.currentDate()
        plans.forEach { plan ->
            val item = loadHabit(habitDao, scheduleDao, plan.habitId) ?: return PlanResult.UnknownHabit(plan.habitId)
            val reviewed = reviewedDates(profileDao, reviewDao, plan.localDate)
            val logged = logDao.find(plan.habitId, plan.localDate)?.let { !it.sync.isDeleted } == true
            val result = checkPlan(item, plan, today, reviewed, logged)
            if (result != PlanCheck.OK) return PlanResult.Rejected(plan.habitId, result)
        }
        return null
    }

    /** Aborta la transacción para que Room la deshaga. */
    private class PlanWindowClosed(val result: PlanResult) : RuntimeException()
}
