package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.LifeMark
import com.isiteki.app.domain.rules.LifeMarkError
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

// Contrato de datos de las fechas marcadas en VIDA (D-039). Tabla local: nunca se sube. Las
// escrituras revalidan las reglas (`validateLifeMark`) con el perfil guardado.

sealed interface LifeMarkResult {
    data object Ok : LifeMarkResult
    data object NoProfile : LifeMarkResult

    /** Esa marca no existe (o ya se borró). */
    data object NotFound : LifeMarkResult

    /** No se escribió nada. */
    data class Invalid(val errors: Set<LifeMarkError>) : LifeMarkResult
}

interface LifeMarkRepository {
    /** Marcas vivas del perfil, por fecha. */
    fun observeMarks(): Flow<List<LifeMark>>

    /** Marca [date] con [label] (normalizada a una línea). Como mucho 100 por perfil. */
    suspend fun add(date: LocalDate, label: String): LifeMarkResult

    /** Cambia la fecha y la etiqueta de la marca [id]. */
    suspend fun update(id: String, date: LocalDate, label: String): LifeMarkResult

    /** Borra la marca [id] (etiqueta vacía, nunca `DELETE`). */
    suspend fun delete(id: String): LifeMarkResult
}
