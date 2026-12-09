package com.isiteki.app.data.repository

import com.isiteki.app.data.local.FutureSelfDao
import com.isiteki.app.data.local.FutureSelfEntity
import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.ProfileWriteResult
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.PROFILE_NAME_MAX
import com.isiteki.app.domain.rules.isValidBirthDate
import com.isiteki.app.domain.rules.isValidFutureSelf
import com.isiteki.app.domain.rules.isValidLifeHorizon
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
    private val futureSelfDao: FutureSelfDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : ProfileRepository {

    override fun observeProfile(): Flow<Profile?> = profileDao.observe().map { it?.toDomain() }

    override fun observeFutureSelf(): Flow<List<FutureSelf>> =
        futureSelfDao.observeAll().map { rows -> rows.map { it.toDomain() }.sortedBy { it.area.ordinal } }

    override suspend fun completeOnboarding(input: OnboardingInput): SetupResult {
        val errors = validateOnboarding(input)
        if (errors.isNotEmpty()) return SetupResult.Invalid(errors)
        return tx.inTransaction {
            if (profileDao.get() != null) return@inTransaction SetupResult.AlreadySetUp
            // Una sola lectura del día: con ella se valida el nacimiento y se fija el inicio.
            val today = dates.currentDate()
            if (input.birthDate != null && !isValidBirthDate(input.birthDate, today)) {
                return@inTransaction SetupResult.Invalid(setOf(OnboardingError.BIRTH_DATE_INVALID))
            }
            val now = dates.nowMillis()
            val profileId = randomId()
            profileDao.insert(
                ProfileEntity(
                    id = profileId,
                    name = input.name.trim(),
                    startDate = today,
                    reviewTime = input.reviewTime,
                    birthDate = input.birthDate,
                    lifeHorizonYears = input.lifeHorizonYears,
                    sync = SyncColumns.new(now),
                ),
            )
            input.habits.forEachIndexed { index, habit ->
                insertHabit(habitDao, scheduleDao, profileId, habit.draft, habit.templateKey, index, today, now)
            }
            input.futureSelf.forEach { futureSelfDao.upsert(FutureSelfEntity(it.area, it.phrase.trim(), it.goalHours)) }
            SetupResult.Ok(profileId)
        }
    }

    override suspend fun updateName(name: String): ProfileWriteResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > PROFILE_NAME_MAX) return ProfileWriteResult.INVALID
        return updateProfile { it.copy(name = trimmed) }
    }

    override suspend fun updateBirthDate(birthDate: LocalDate): ProfileWriteResult {
        if (!isValidBirthDate(birthDate, dates.currentDate())) return ProfileWriteResult.INVALID
        return updateProfile { it.copy(birthDate = birthDate) }
    }

    override suspend fun updateLifeHorizon(years: Int): ProfileWriteResult {
        if (!isValidLifeHorizon(years)) return ProfileWriteResult.INVALID
        return updateProfile { it.copy(lifeHorizonYears = years) }
    }

    override suspend fun updateReviewTime(time: LocalTime): ProfileWriteResult = updateProfile { it.copy(reviewTime = time) }

    override suspend fun setFutureSelf(item: FutureSelf): ProfileWriteResult {
        val clean = item.copy(phrase = item.phrase.trim())
        if (!isValidFutureSelf(clean)) return ProfileWriteResult.INVALID
        return tx.inTransaction {
            if (profileDao.get() == null) return@inTransaction ProfileWriteResult.NO_PROFILE
            futureSelfDao.upsert(FutureSelfEntity(clean.area, clean.phrase, clean.goalHours))
            ProfileWriteResult.OK
        }
    }

    /** Cambia el perfil y lo deja pendiente de subir, en una transacción. */
    private suspend fun updateProfile(change: (ProfileEntity) -> ProfileEntity): ProfileWriteResult = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction ProfileWriteResult.NO_PROFILE
        profileDao.upsert(change(profile).copy(sync = profile.sync.touched(dates.nowMillis())))
        ProfileWriteResult.OK
    }
}
