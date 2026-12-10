package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Milestone
import kotlinx.coroutines.flow.Flow

// Contrato de datos de los hitos (D-034). Tabla local, sin sync: se pueden recalcular con
// `domain/rules/MilestoneRules.kt`. Qué se guarda lo decide `milestonesToStore`.

interface MilestoneRepository {
    /** Todos los hitos guardados, celebrados o no. */
    fun observeMilestones(): Flow<List<Milestone>>

    suspend fun getMilestones(): List<Milestone>

    /**
     * Evalúa y guarda los hitos del perfil activo **en una transacción**: perfil, hábitos, registros,
     * revisiones, hitos guardados y marca de siembra se leen y se escriben juntos (una sola generación
     * de datos). La primera vez para un perfil siembra lo ya alcanzado como celebrado y deja la marca
     * en la misma transacción. Sin perfil no hace nada. Las escrituras de progreso (registros y
     * revisión) hacen lo mismo dentro de su propia transacción.
     */
    suspend fun evaluate()

    /** El hito [id] ya se mostró: no vuelve nunca. */
    suspend fun markCelebrated(id: String)
}
