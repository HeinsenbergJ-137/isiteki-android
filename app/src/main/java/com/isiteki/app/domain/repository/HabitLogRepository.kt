package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.rules.LogCheck
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

sealed interface LogResult {
    data object Ok : LogResult
    data class Rejected(val reason: LogCheck) : LogResult
    data object UnknownHabit : LogResult
}

interface HabitLogRepository {
    fun observeLogs(): Flow<List<HabitLog>>

    /**
     * Marca o desmarca [habitId] en [date]. [date] es el día de la lista que el usuario tocó (hoy o
     * ayer, D-016); se revalida al escribir con `checkLog`: ventana de 2 días, que el hábito tocara
     * ese día y que su revisión no esté confirmada.
     */
    suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult
}
