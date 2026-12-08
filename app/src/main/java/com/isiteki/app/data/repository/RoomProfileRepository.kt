package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.DEFAULT_LIFE_HORIZON_YEARS
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.DemoProfile
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.habitsToCreate
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.validateOnboarding
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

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
            val profileId = createProfile(
                name = input.name.trim(),
                birthDate = DemoProfile.BIRTH_DATE,
                reviewTime = input.reviewTime,
                habits = habitsToCreate(input).map {
                    HabitDraft(it.title, it.area, it.type, it.minutes, it.cadence) to it.templateKey
                },
            )
            SetupResult.Ok(profileId)
        }
    }

    override suspend fun ensureDemoProfile() {
        tx.inTransaction {
            if (profileDao.get() != null) return@inTransaction
            createProfile(
                name = DemoProfile.NAME,
                birthDate = DemoProfile.BIRTH_DATE,
                reviewTime = DEMO_REVIEW_TIME,
                habits = DemoProfile.HABITS.map { it.toDraft() to null },
            )
        }
    }

    /** Perfil con inicio hoy y sus hábitos en orden. Se llama dentro de una transacción. */
    private suspend fun createProfile(
        name: String,
        birthDate: LocalDate,
        reviewTime: LocalTime,
        habits: List<Pair<HabitDraft, String?>>,
    ): String {
        val today = dates.currentDate()
        val now = dates.nowMillis()
        val profileId = randomId()
        profileDao.insert(
            ProfileEntity(
                id = profileId,
                name = name,
                startDate = today,
                reviewTime = reviewTime,
                birthDate = birthDate,
                lifeHorizonYears = DEFAULT_LIFE_HORIZON_YEARS,
                sync = SyncColumns.new(now),
            ),
        )
        habits.forEachIndexed { index, (draft, templateKey) ->
            insertHabit(habitDao, scheduleDao, profileId, draft, templateKey, index, today, now)
        }
        return profileId
    }

    private companion object {
        /** Hora de la revisión de la mañana por defecto (Fase 3, §2). */
        val DEMO_REVIEW_TIME = LocalTime(8, 0)
    }
}
