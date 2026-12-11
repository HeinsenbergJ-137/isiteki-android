package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.MonthPrepError
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

// Contrato de datos del plan del mes (D-031). Las escrituras revalidan las reglas de dominio con el
// "hoy" vigente en el momento de escribir y devuelven un resultado tipado.

sealed interface MonthPlanResult {
    data object Ok : MonthPlanResult
    data object NoProfile : MonthPlanResult

    /** El mantra y los objetivos solo se tocan en el mes en curso (`isMonthPlanEditable`). */
    data object NotEditable : MonthPlanResult

    /** Ese hueco no tiene objetivo. */
    data object UnknownGoal : MonthPlanResult

    /** No se escribió nada. */
    data class Invalid(val errors: Set<MonthPrepError>) : MonthPlanResult
}

/**
 * Lo necesario para abrir «Prepara el mes», leído en **una transacción** (Codex, segunda pasada 2):
 * un `LISTO` concurrente no puede dejar hábitos de una versión y plan de otra.
 *
 * @param habits todos los hábitos con su programación, archivados incluidos.
 * @param lastReviewed último día cerrado por una revisión confirmada.
 * @param plan el plan del mes que se prepara, si existe.
 * @param currentPlan el plan del mes en curso de [today] (sugerencia de mantra), si existe.
 */
data class MonthPrepSnapshot(
    val today: LocalDate,
    val habits: List<HabitWithSchedules>,
    val lastReviewed: LocalDate?,
    val plan: MonthPlan?,
    val currentPlan: MonthPlan?,
)

interface MonthPlanRepository {
    /** Planes de todos los meses, del más antiguo al más reciente. */
    fun observePlans(): Flow<List<MonthPlan>>

    /** Foto fija para abrir «Prepara el mes» de [month], en una sola transacción. */
    suspend fun loadPrepSnapshot(month: YearMonth): MonthPrepSnapshot

    /** Mantra del mes en curso (`null` o vacío lo quita). Como mucho 40 grafemas. */
    suspend fun setMantra(month: YearMonth, mantra: String?): MonthPlanResult

    /**
     * Protagonista del mes en curso (D-039): un hábito que existe algún día de lo que queda del mes
     * (`canLead`), o `null` para quitarlo. Otro mes da `NotEditable`; un hábito que no vale,
     * `Invalid(UNKNOWN_LEAD)`.
     */
    suspend fun setLead(month: YearMonth, habitId: String?): MonthPlanResult

    /** Marca o desmarca el objetivo [slot] del mes en curso. No da horas ni toca la racha. */
    suspend fun setGoalDone(month: YearMonth, slot: Int, done: Boolean): MonthPlanResult

    /**
     * `LISTO` de «Prepara el mes» en **una transacción**: valida ([com.isiteki.app.domain.rules.validateMonthPrep]),
     * aplica los cambios de hábitos que decide `monthPlanChanges` (altas, archivos, versiones y
     * cambios pendientes) y guarda mantra, objetivos, protagonista y `prepared_at`; la reflexión, si
     * la hay, va al plan del mes que se cierra (`reflectionMonth`, D-039). Si algo falla no escribe nada.
     * Solo el mes que toca hoy; un reintento del mismo `LISTO` ya guardado da `Ok` sin escribir, y un
     * formulario abierto antes de otra preparación da `STALE` (`prepVersionCheck`).
     */
    suspend fun prepare(prep: MonthPrep): MonthPlanResult
}
