package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.domain.rules.DayNoteCheck
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

// Contrato de datos de «lo mejor del día» (D-031). Tabla local: nunca se sube (D-023).

sealed interface DayNoteResult {
    data object Ok : DayNoteResult

    /** No se escribió nada. */
    data class Rejected(val reason: DayNoteCheck) : DayNoteResult
}

interface DayNoteRepository {
    /** Todas las notas no vacías, por fecha. */
    fun observeNotes(): Flow<List<DayNote>>

    /**
     * Escribe «lo mejor del día» de [date] desde Mes: hoy, o ayer mientras siga abierto
     * (`checkDayNote`, revalidado con el reloj de ahora). Vacío o `null` lo borra.
     */
    suspend fun setBestOfDay(date: LocalDate, text: String?): DayNoteResult
}
