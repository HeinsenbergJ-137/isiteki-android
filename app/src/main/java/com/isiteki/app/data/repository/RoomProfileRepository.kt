package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitEntity
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.HabitScheduleEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.habitsToCreate
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.scheduleId
import com.isiteki.app.domain.rules.validateOnboarding
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DayOfWeek

// Implementación Room. Las reglas las decide `domain`; aquí solo se aplican dentro de
// transacciones y se traducen a filas con columnas de sync (D-001).

class RoomProfileRepository(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : ProfileRepository {

    override fun observeProfile(): Flow<Profile?> = profileDao.observe().map { it?.toDomain() }

    override suspend fun completeOnboarding(input: OnboardingInput): SetupResult {
        val errors = validateOnboarding(input)
        if (errors.isNotEmpty()) return SetupResult.Invalid(errors)
        return tx.inTransaction {
            if (profileDao.get() != null) return@inTransaction SetupResult.AlreadySetUp
            val today = dates.currentDate()
            val now = dates.nowMillis()
            val profileId = randomId()
            profileDao.insert(
                ProfileEntity(
                    id = profileId,
                    name = input.name.trim(),
                    startDate = today,
                    reviewTime = input.reviewTime,
                    sync = SyncColumns.new(now),
                ),
            )
            habitsToCreate(input).forEachIndexed { index, new ->
                val habitId = randomId()
                habitDao.upsert(
                    HabitEntity(
                        id = habitId,
                        profileId = profileId,
                        title = new.title,
                        area = new.area,
                        type = new.type,
                        templateKey = new.templateKey,
                        sortOrder = index,
                        createdOn = today,
                        archivedOn = null,
                        sync = SyncColumns.new(now),
                    ),
                )
                scheduleDao.upsert(
                    HabitScheduleEntity(
                        id = scheduleId(habitId, today),
                        habitId = habitId,
                        effectiveFrom = today,
                        daysOfWeek = DayOfWeek.entries.toSet(),
                        sync = SyncColumns.new(now),
                    ),
                )
            }
            SetupResult.Ok(profileId)
        }
    }
}
