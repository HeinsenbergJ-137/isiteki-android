package com.isiteki.app.data.repository

import com.isiteki.app.data.local.MilestoneDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.repository.MilestoneRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Implementación Room de los hitos (D-034). Solo traduce filas: qué se guarda lo decide `domain`.

class RoomMilestoneRepository(
    private val milestoneDao: MilestoneDao,
    private val ledger: MilestoneLedger,
    private val tx: TransactionRunner,
) : MilestoneRepository {

    override fun observeMilestones(): Flow<List<Milestone>> = milestoneDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getMilestones(): List<Milestone> = milestoneDao.getAll().map { it.toDomain() }

    override suspend fun evaluate() = tx.inTransaction { ledger.updateNow() }

    override suspend fun markCelebrated(id: String) = milestoneDao.markCelebrated(id)
}
