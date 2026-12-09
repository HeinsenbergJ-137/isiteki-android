package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.DayOfWeek

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

sealed interface HabitWriteResult {
    data object Ok : HabitWriteResult
    data object UnknownHabit : HabitWriteResult
    data object AlreadyArchived : HabitWriteResult
    data object Invalid : HabitWriteResult
}

interface HabitRepository {
    /** Todos los hábitos, archivados incluidos (hacen falta para el historial y la racha). */
    fun observeHabits(): Flow<List<HabitWithSchedules>>

    /**
     * Archiva desde hoy. Los días anteriores conservan historia y XP. Si una revisión ya cerró hoy
     * o un día posterior (reloj que retrocede), desde el día siguiente al cierre (D-003).
     */
    suspend fun archive(habitId: String): HabitWriteResult

    /** Nueva versión de programación desde hoy (D-002), con el mismo límite de cierre que [archive]. */
    suspend fun reschedule(habitId: String, days: Set<DayOfWeek>): HabitWriteResult
}
