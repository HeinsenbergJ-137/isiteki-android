package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Milestone
import kotlinx.coroutines.flow.Flow

// Contrato de datos de los hitos (D-034). Tabla local, sin sync: se pueden recalcular con
// `domain/rules/MilestoneRules.kt`. Quién decide qué se guarda: `CheckMilestones`.

interface MilestoneRepository {
    /** Todos los hitos guardados, celebrados o no. */
    fun observeMilestones(): Flow<List<Milestone>>

    suspend fun getMilestones(): List<Milestone>

    /**
     * Guarda [milestones] calculados con los datos del perfil [profileId], en una transacción. Los que
     * ya existen se ignoran (nunca se pisa `celebrated` ni el primer día). Si el perfil activo ya no es
     * [profileId] (se cargó un escenario o se reiniciaron los datos a mitad), no escribe nada y
     * devuelve `false`.
     */
    suspend fun record(profileId: String, milestones: List<Milestone>): Boolean

    /** El hito [id] ya se mostró: no vuelve nunca. */
    suspend fun markCelebrated(id: String)
}
