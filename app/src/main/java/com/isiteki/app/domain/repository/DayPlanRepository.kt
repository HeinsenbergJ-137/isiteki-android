package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.rules.PlanCheck
import kotlinx.coroutines.flow.Flow

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

sealed interface PlanResult {
    data object Ok : PlanResult

    /** [habitId] es el hábito rechazado (el primero, si se guardaban varios). */
    data class Rejected(val habitId: String, val reason: PlanCheck) : PlanResult

    data class UnknownHabit(val habitId: String) : PlanResult
}

/** Plan de un día por hábito (D-028): hora, minutos y «quitado de hoy» solo para ese día. */
interface DayPlanRepository {
    /** Planes activos de todos los días (sin tombstones). */
    fun observePlans(): Flow<List<DayPlan>>

    /**
     * Guarda el plan de un hábito para un día (cada cambio de «Solo hoy»). Se revalida con
     * `checkPlan` y el hoy vigente: solo hoy o mañana, solo si el hábito toca ese día y con minutos
     * dentro de `dayMinutesRange`. Reutiliza la fila de (hábito, día).
     */
    suspend fun save(plan: DayPlan): PlanResult

    /**
     * Guarda varios planes en una sola transacción (LISTO del plan del día): o todos o ninguno. Si
     * uno no pasa `checkPlan`, no se escribe nada.
     */
    suspend fun saveAll(plans: List<DayPlan>): PlanResult
}
