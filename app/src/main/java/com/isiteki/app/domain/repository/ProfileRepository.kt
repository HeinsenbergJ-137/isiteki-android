package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingInput
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

sealed interface SetupResult {
    data class Ok(val profileId: String) : SetupResult
    data class Invalid(val errors: Set<OnboardingError>) : SetupResult
    data object AlreadySetUp : SetupResult
}

/** Resultado de cambiar un dato del perfil desde Ajustes. */
enum class ProfileWriteResult { OK, NO_PROFILE, INVALID }

interface ProfileRepository {
    /** `null` hasta completar el onboarding. */
    fun observeProfile(): Flow<Profile?>

    /**
     * Frases del yo futuro, una por área que tenga fila (vacío para los perfiles anteriores a la
     * Fase 4). Privadas: nunca se suben (D-023, punto 6).
     */
    fun observeFutureSelf(): Flow<List<FutureSelf>>

    /** Crea perfil, hábitos, su programación y el yo futuro en una sola transacción. */
    suspend fun completeOnboarding(input: OnboardingInput): SetupResult

    suspend fun updateName(name: String): ProfileWriteResult

    suspend fun updateBirthDate(birthDate: LocalDate): ProfileWriteResult

    suspend fun updateLifeHorizon(years: Int): ProfileWriteResult

    /** Hora de la revisión de la mañana. */
    suspend fun updateReviewTime(time: LocalTime): ProfileWriteResult

    /** Guarda la frase y la meta de un área (crea su fila si no existía). */
    suspend fun setFutureSelf(item: FutureSelf): ProfileWriteResult
}
