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
 * @property soundsEnabled sonidos al marcar (D-030). Activados por defecto.
 * @property habitAlarmsEnabled avisos a la hora de cada hábito (D-029). Activados por defecto.
 * @property plannedDates días con el plan confirmado (como mucho hoy y mañana, D-028).
 * @property milestonesSeededFor perfil para el que ya se guardaron, sin mostrarse, los hitos que
 * tenía al llegar la Fase 8 (D-034). Otro perfil (nuevo, reiniciado o de un escenario) se siembra otra vez.
 * @property lowMoodDismissedWeek lunes de la semana en que se tocó `ENTENDIDO` en la tarjeta de ánimo
 * bajo sostenido (D-037): esa semana no vuelve.
 */
data class LocalSettings(
    val hardMode: Boolean = true,
    val editHintSeen: Boolean = false,
    val fullDayCelebratedOn: LocalDate? = null,
    val morningReminder: Boolean = true,
    val eveningReminder: Boolean = true,
    val eveningTime: LocalTime = DEFAULT_EVENING_TIME,
    val soundsEnabled: Boolean = true,
    val habitAlarmsEnabled: Boolean = true,
    val plannedDates: Set<LocalDate> = emptySet(),
    val milestonesSeededFor: String? = null,
    val lowMoodDismissedWeek: LocalDate? = null,
)

interface SettingsRepository {
    fun observe(): Flow<LocalSettings>

    suspend fun setHardMode(enabled: Boolean)

    suspend fun markEditHintSeen()

    suspend fun markFullDayCelebrated(date: LocalDate)

    suspend fun setMorningReminder(enabled: Boolean)

    suspend fun setEveningReminder(enabled: Boolean)

    suspend fun setEveningTime(time: LocalTime)

    suspend fun setSoundsEnabled(enabled: Boolean)

    suspend fun setHabitAlarmsEnabled(enabled: Boolean)

    /**
     * Marca [date] como planificado visto desde [today]: guarda `plannedDatesAfter` (olvida los días
     * pasados y como mucho recuerda 2), en una sola escritura.
     */
    suspend fun markDayPlanned(date: LocalDate, today: LocalDate)

    /** Los hitos ya alcanzados de [profileId] están guardados sin mostrarse (D-034). */
    suspend fun markMilestonesSeeded(profileId: String)

    /** `ENTENDIDO` en la tarjeta de ánimo bajo: no vuelve en la semana que empieza en [weekStart] (D-037). */
    suspend fun dismissLowMoodCard(weekStart: LocalDate)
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
