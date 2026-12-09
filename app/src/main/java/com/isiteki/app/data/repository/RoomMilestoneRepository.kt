package com.isiteki.app.data.repository

import com.isiteki.app.data.local.MilestoneDao
import com.isiteki.app.data.local.MilestoneEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.repository.MilestoneRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Implementación Room de los hitos (D-034). Solo traduce filas: qué se guarda lo decide `domain`.

class RoomMilestoneRepository(
    private val profileDao: ProfileDao,
    private val milestoneDao: MilestoneDao,
    private val tx: TransactionRunner,
) : MilestoneRepository {

    override fun observeMilestones(): Flow<List<Milestone>> = milestoneDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getMilestones(): List<Milestone> = milestoneDao.getAll().map { it.toDomain() }

    override suspend fun record(profileId: String, milestones: List<Milestone>): Boolean = tx.inTransaction {
        if (profileDao.get()?.id != profileId) return@inTransaction false
        if (milestones.isNotEmpty()) milestoneDao.insertNew(milestones.map(MilestoneEntity::of))
        true
    }

    override suspend fun markCelebrated(id: String) = milestoneDao.markCelebrated(id)
}
