package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.ReviewAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

// Contratos de datos. La UI y los ViewModels dependen de estas interfaces, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

/** Día local del dispositivo. Inyectable con un reloj falso en los tests. */
interface DateProvider {
    /** Hoy; se actualiza al cruzar la medianoche y al volver a primer plano. */
    val today: StateFlow<LocalDate>

    /** Hoy, leído del reloj en este instante (para revalidar dentro de una transacción). */
    fun currentDate(): LocalDate

    /** Epoch ms UTC, solo para auditoría (`created_at` / `updated_at`). */
    fun nowMillis(): Long
}

sealed interface SetupResult {
    data class Ok(val profileId: String) : SetupResult
    data class Invalid(val errors: Set<OnboardingError>) : SetupResult
    data object AlreadySetUp : SetupResult
}

interface ProfileRepository {
    /** `null` hasta completar el onboarding. */
    fun observeProfile(): Flow<Profile?>

    /** Crea perfil, hábitos y su programación en una sola transacción. */
    suspend fun completeOnboarding(input: OnboardingInput): SetupResult
}

sealed interface HabitWriteResult {
    data object Ok : HabitWriteResult
    data object UnknownHabit : HabitWriteResult
    data object AlreadyArchived : HabitWriteResult
    data object Invalid : HabitWriteResult
}

interface HabitRepository {
    /** Todos los hábitos, archivados incluidos (hacen falta para el historial y la racha). */
    fun observeHabits(): Flow<List<HabitWithSchedules>>

    /** Archiva desde hoy. Los días anteriores conservan historia y XP. */
    suspend fun archive(habitId: String): HabitWriteResult

    /** Nueva versión de programación desde hoy (D-002). */
    suspend fun reschedule(habitId: String, days: Set<DayOfWeek>): HabitWriteResult
}

sealed interface LogResult {
    data object Ok : LogResult
    data class Rejected(val reason: LogCheck) : LogResult
    data object UnknownHabit : LogResult
}

interface HabitLogRepository {
    fun observeLogs(): Flow<List<HabitLog>>

    /**
     * Marca o desmarca [habitId] en [date]. [date] es la fecha fijada al tocar; se revalida
     * contra el hoy vigente al escribir.
     */
    suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult
}

/**
 * Lo que el usuario deja en la pantalla de revisión.
 *
 * @param target día revisado, fijado al abrir la revisión.
 * @param initiallyDoneHabitIds hábitos marcados cuando el usuario abrió la revisión (lo que vio).
 * @param doneHabitIds hábitos que el usuario deja marcados. Solo se aplican las diferencias con
 * [initiallyDoneHabitIds]: una marca llegada después de abrir y que el usuario no tocó se conserva.
 */
data class ReviewDraft(
    val target: LocalDate,
    val initiallyDoneHabitIds: Set<String>,
    val doneHabitIds: Set<String>,
    val sleepHours: Float?,
    val memorableMoment: String?,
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
     * Aplica correcciones + sueño + momento + confirmación en **una transacción**, tras
     * revalidar ventana y estado con el hoy vigente (D-003). Si algo falla no escribe nada.
     */
    suspend fun confirm(draft: ReviewDraft): ReviewResult
}
