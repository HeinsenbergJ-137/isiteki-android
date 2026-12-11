package com.isiteki.app.data.repository

import com.isiteki.app.data.local.LifeMarkDao
import com.isiteki.app.data.local.LifeMarkEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.LifeMark
import com.isiteki.app.domain.repository.LifeMarkRepository
import com.isiteki.app.domain.repository.LifeMarkResult
import com.isiteki.app.domain.rules.normalizeLine
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.validateLifeMark
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.LocalDate

// Implementación Room de las fechas marcadas en VIDA (D-039). `life_marks` es local: sin columnas de
// sync. Borrar deja la etiqueta vacía (ARCHITECTURE.md §5.3), como «lo mejor del día».

class RoomLifeMarkRepository(
    private val profileDao: ProfileDao,
    private val lifeMarkDao: LifeMarkDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : LifeMarkRepository {

    override fun observeMarks(): Flow<List<LifeMark>> = combine(profileDao.observe(), lifeMarkDao.observeAll()) { profile, rows ->
        if (profile == null) emptyList() else rows.filter { it.profileId == profile.id }.map { it.toDomain() }
    }

    override suspend fun add(date: LocalDate, label: String): LifeMarkResult = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction LifeMarkResult.NoProfile
        val errors = validateLifeMark(date, label, profile.birthDate, profile.lifeHorizonYears, lifeMarkDao.count(profile.id))
        if (errors.isNotEmpty()) return@inTransaction LifeMarkResult.Invalid(errors)
        val row = LifeMarkEntity(randomId(), profile.id, date, checkNotNull(normalizeLine(label)), dates.nowMillis())
        lifeMarkDao.upsert(row)
        LifeMarkResult.Ok
    }

    override suspend fun update(id: String, date: LocalDate, label: String): LifeMarkResult = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction LifeMarkResult.NoProfile
        val row = liveMark(id, profile.id) ?: return@inTransaction LifeMarkResult.NotFound
        // La que se edita no cuenta para el tope.
        val others = lifeMarkDao.count(profile.id) - 1
        val errors = validateLifeMark(date, label, profile.birthDate, profile.lifeHorizonYears, others)
        if (errors.isNotEmpty()) return@inTransaction LifeMarkResult.Invalid(errors)
        lifeMarkDao.upsert(row.copy(date = date, label = checkNotNull(normalizeLine(label))))
        LifeMarkResult.Ok
    }

    override suspend fun delete(id: String): LifeMarkResult = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction LifeMarkResult.NoProfile
        val row = liveMark(id, profile.id) ?: return@inTransaction LifeMarkResult.NotFound
        lifeMarkDao.upsert(row.copy(label = ""))
        LifeMarkResult.Ok
    }

    private suspend fun liveMark(id: String, profileId: String): LifeMarkEntity? =
        lifeMarkDao.find(id)?.takeIf { it.profileId == profileId && it.label.isNotEmpty() }
}
