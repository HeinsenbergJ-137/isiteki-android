package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.rules.PlanCheck
import com.isiteki.app.domain.rules.SnoozeCheck
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

sealed interface PlanResult {
    data object Ok : PlanResult

    /** [habitId] es el hábito rechazado (el primero, si se guardaban varios). */
    data class Rejected(val habitId: String, val reason: PlanCheck) : PlanResult

    data class UnknownHabit(val habitId: String) : PlanResult
}

/** Resultado de `+10 MIN` desde un aviso (D-029). */
sealed interface SnoozeResult {
    /** Hora nueva guardada en el plan del día. */
    data class Ok(val time: LocalTime) : SnoozeResult

    /** No se movió nada: sin hora, ya no cabe otra hoy o el hábito ya no está pendiente. */
    data class Refused(val reason: SnoozeCheck) : SnoozeResult

    /** El día ya no se puede planificar (pasado, cerrado por una revisión...). */
    data class Rejected(val reason: PlanCheck) : SnoozeResult

    data object UnknownHabit : SnoozeResult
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

    /**
     * `+10 MIN` en una transacción: relee el plan de [habitId] en [date], comprueba que sigue
     * pendiente (sin registro ni quitado) y que el día se puede planificar, y cambia **solo la hora**
     * (`snoozePlan`, visto a las [now]): una edición de minutos simultánea no se pierde.
     */
    suspend fun snooze(habitId: String, date: LocalDate, now: LocalTime): SnoozeResult
}
