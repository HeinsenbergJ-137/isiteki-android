package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.rules.ReviewAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

/**
 * Lo que el usuario deja en la pantalla de revisión.
 *
 * @param target día revisado, fijado al abrir la revisión.
 * @param initiallyDoneHabitIds hábitos marcados cuando el usuario abrió la revisión (lo que vio).
 * @param doneHabitIds hábitos que el usuario deja marcados. Solo se aplican las diferencias con
 * [initiallyDoneHabitIds]: una marca llegada después de abrir y que el usuario no tocó se conserva.
 * @param bestOfDay «lo mejor del día» de [target] (D-031). Se guarda en `day_notes`; vacío lo borra.
 */
data class ReviewDraft(
    val target: LocalDate,
    val initiallyDoneHabitIds: Set<String>,
    val doneHabitIds: Set<String>,
    val sleepHours: Float?,
    val bestOfDay: String?,
)

sealed interface ReviewResult {
    data object Ok : ReviewResult

    /** No se escribió nada: expirada, ya hecha o no aplicable. */
    data class Rejected(val reason: ReviewAvailability) : ReviewResult
    data object NoProfile : ReviewResult
}

interface MorningReviewRepository {
    fun observeReviews(): Flow<List<MorningReview>>

    /**
     * Aplica correcciones + sueño + lo mejor del día + confirmación en **una transacción**, tras
     * revalidar ventana y estado con el hoy vigente (D-003). Si algo falla no escribe nada.
     */
    suspend fun confirm(draft: ReviewDraft): ReviewResult
}
