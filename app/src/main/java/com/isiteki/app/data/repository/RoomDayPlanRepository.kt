package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitDayPlanDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.PlanResult
import com.isiteki.app.domain.rules.PlanCheck
import com.isiteki.app.domain.rules.checkPlan
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Implementación Room. Las reglas las decide `domain` (`PlanRules.kt`, D-028); aquí solo se aplican
// dentro de transacciones y se traducen a filas con columnas de sync (D-001).

class RoomDayPlanRepository(
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val planDao: HabitDayPlanDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : DayPlanRepository {

    override fun observePlans(): Flow<List<DayPlan>> =
        planDao.observeActive().map { list -> list.map { it.toDomain() } }

    override suspend fun save(plan: DayPlan): PlanResult = saveAll(listOf(plan))

    override suspend fun saveAll(plans: List<DayPlan>): PlanResult = tx.inTransaction {
        // Primero se valida todo con el hoy vigente AHORA; un rechazo no escribe nada.
        val today = dates.currentDate()
        plans.forEach { plan ->
            val item = loadHabit(habitDao, scheduleDao, plan.habitId) ?: return@inTransaction PlanResult.UnknownHabit(plan.habitId)
            val check = checkPlan(item, plan, today)
            if (check != PlanCheck.OK) return@inTransaction PlanResult.Rejected(plan.habitId, check)
        }
        val now = dates.nowMillis()
        plans.forEach { writePlan(planDao, it, now) }
        PlanResult.Ok
    }
}
