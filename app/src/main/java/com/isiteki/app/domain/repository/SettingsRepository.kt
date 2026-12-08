package com.isiteki.app.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

// Contrato de datos. Ajustes locales del dispositivo: no se sincronizan (D-018).

/**
 * @property hardMode modo duro (mensajes con la semana de vida). Activado por defecto.
 * @property editHintSeen el usuario ya editó un hábito: no se vuelve a mostrar la pista.
 * @property fullDayCelebratedOn último día con la celebración «DÍA QUE CUENTA» ya mostrada.
 */
data class LocalSettings(
    val hardMode: Boolean = true,
    val editHintSeen: Boolean = false,
    val fullDayCelebratedOn: LocalDate? = null,
)

interface SettingsRepository {
    fun observe(): Flow<LocalSettings>

    suspend fun setHardMode(enabled: Boolean)

    suspend fun markEditHintSeen()

    suspend fun markFullDayCelebrated(date: LocalDate)
}
