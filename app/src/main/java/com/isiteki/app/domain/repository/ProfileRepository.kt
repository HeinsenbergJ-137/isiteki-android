package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingInput
import kotlinx.coroutines.flow.Flow

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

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

    /**
     * Si no hay perfil, crea el perfil de prueba de la Fase 3 (`DemoProfile`) con sus hábitos, en una
     * sola transacción. Si ya hay uno, no hace nada. Se sustituye por el onboarding de la Fase 4.
     */
    suspend fun ensureDemoProfile()
}
