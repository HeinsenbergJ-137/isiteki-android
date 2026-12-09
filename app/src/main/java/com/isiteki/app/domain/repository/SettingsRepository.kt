package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.DEFAULT_EVENING_TIME
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Contrato de datos. Ajustes locales del dispositivo: no se sincronizan (D-018).

/**
 * @property hardMode modo duro (mensajes con la semana de vida). Activado por defecto.
 * @property editHintSeen el usuario ya editó un hábito: no se vuelve a mostrar la pista.
 * @property fullDayCelebratedOn último día con la celebración «DÍA QUE CUENTA» ya mostrada.
 * @property morningReminder aviso de la revisión de la mañana (a la hora del perfil). Los avisos llegan en la Fase 5.
 * @property eveningReminder aviso de la noche, solo si aún no has cumplido nada.
 * @property eveningTime hora del aviso de la noche (21:00 por defecto).
 */
data class LocalSettings(
    val hardMode: Boolean = true,
    val editHintSeen: Boolean = false,
    val fullDayCelebratedOn: LocalDate? = null,
    val morningReminder: Boolean = true,
    val eveningReminder: Boolean = true,
    val eveningTime: LocalTime = DEFAULT_EVENING_TIME,
)

interface SettingsRepository {
    fun observe(): Flow<LocalSettings>

    suspend fun setHardMode(enabled: Boolean)

    suspend fun markEditHintSeen()

    suspend fun markFullDayCelebrated(date: LocalDate)

    suspend fun setMorningReminder(enabled: Boolean)

    suspend fun setEveningReminder(enabled: Boolean)

    suspend fun setEveningTime(time: LocalTime)
}

/**
 * Borrador del onboarding (texto de [com.isiteki.app.domain.rules.encodeDraft]): sobrevive a cerrar
 * la app a mitad. Local, como los ajustes.
 */
interface OnboardingDraftStore {
    suspend fun loadDraft(): String?

    suspend fun saveDraft(encoded: String)

    suspend fun clearDraft()

    /**
     * Cierre del onboarding, después de crear el perfil en Room: aplica el modo duro y la hora de la
     * noche elegidos y borra el borrador, todo en una sola escritura (o todo o nada).
     */
    suspend fun finishOnboarding(hardMode: Boolean, eveningTime: LocalTime)
}
