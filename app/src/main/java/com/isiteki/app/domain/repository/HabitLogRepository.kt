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

/** Resultado de `HECHO` en un aviso (D-029): si creó el registro y con cuántos minutos congelados. */
sealed interface DoneResult {
    /** Registro nuevo con [minutes] congelados (los efectivos del día al escribir). */
    data class Created(val minutes: Int) : DoneResult

    /** Ya estaba registrado (desde Hoy, Mes u otro aviso): no se suma nada. */
    data object AlreadyDone : DoneResult

    data class Rejected(val reason: LogCheck) : DoneResult
    data object UnknownHabit : DoneResult
}

interface HabitLogRepository {
    fun observeLogs(): Flow<List<HabitLog>>

    /**
     * Marca o desmarca [habitId] en [date]. [date] es el día de la lista que el usuario tocó (hoy o
     * ayer, D-016); se revalida al escribir con `checkLog`: ventana de 2 días, que el hábito tocara
     * ese día y que su revisión no esté confirmada.
     */
    suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult

    /** Marca [habitId] en [date] como [setDone] y dice si creó el registro y con cuántos minutos. */
    suspend fun markDone(habitId: String, date: LocalDate): DoneResult
}
