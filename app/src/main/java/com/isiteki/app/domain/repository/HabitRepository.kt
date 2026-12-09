package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitDraftError
import kotlinx.coroutines.flow.Flow

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

sealed interface HabitWriteResult {
    data object Ok : HabitWriteResult
    data object UnknownHabit : HabitWriteResult
    data object AlreadyArchived : HabitWriteResult
    data object NoProfile : HabitWriteResult
    data class Invalid(val errors: Set<HabitDraftError>) : HabitWriteResult
}

interface HabitRepository {
    /** Todos los hábitos, archivados incluidos (hacen falta para el historial y la racha). */
    fun observeHabits(): Flow<List<HabitWithSchedules>>

    /**
     * Archiva desde hoy. Los días anteriores conservan historia y horas. Si una revisión ya cerró hoy
     * o un día posterior (reloj que retrocede), desde el día siguiente al cierre (D-003).
     */
    suspend fun archive(habitId: String): HabitWriteResult

    /** Nueva versión de programación desde hoy (D-002), con el mismo límite de cierre que [archive]. */
    suspend fun reschedule(habitId: String, cadence: Cadence): HabitWriteResult

    /** Crea un hábito desde hoy, al final del orden del usuario. */
    suspend fun create(draft: HabitDraft): HabitWriteResult

    /**
     * Guarda la hoja de edición. Nombre, área, tipo y minutos cambian en el hábito: los registros ya
     * hechos conservan sus minutos y su área congelados. Si cambia la cadencia, se crea una versión
     * nueva como en [reschedule]; el pasado no cambia.
     */
    suspend fun update(habitId: String, draft: HabitDraft): HabitWriteResult

    /**
     * Nuevo orden del usuario: [habitIds] de arriba abajo (los que no estén conservan su orden
     * detrás). Solo cambia el orden de la lista, nunca la historia.
     */
    suspend fun reorder(habitIds: List<String>): HabitWriteResult

    /**
     * Aplica los cambios pendientes de «Prepara el mes» que ya valen hoy (`duePendingChanges`, D-031)
     * y devuelve cuántos hábitos cambiaron. Se llama al arrancar y en cada cambio de día.
     */
    suspend fun applyDuePendingChanges(): Int
}
