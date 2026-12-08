package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitEntity
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitLogEntity
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.HabitScheduleEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.MorningReviewEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.repository.DateProvider
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.MorningReviewRepository
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.checkLog
import com.isiteki.app.domain.rules.habitsToCreate
import com.isiteki.app.domain.rules.logId
import com.isiteki.app.domain.rules.normalizeMoment
import com.isiteki.app.domain.rules.normalizeSleepHours
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.reviewCorrections
import com.isiteki.app.domain.rules.reviewId
import com.isiteki.app.domain.rules.scheduleId
import com.isiteki.app.domain.rules.validateOnboarding
import com.isiteki.app.domain.rules.xpFor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

// Implementaciones Room de los repositorios. Las reglas las decide `domain`; aquí solo se
// aplican dentro de transacciones y se traducen a filas con columnas de sync (D-001).

private fun combineHabits(habits: List<HabitEntity>, schedules: List<HabitScheduleEntity>): List<HabitWithSchedules> {
    val byHabit = schedules.groupBy { it.habitId }
    return habits.map { h -> HabitWithSchedules(h.toDomain(), byHabit[h.id].orEmpty().map { it.toDomain() }) }
}

private suspend fun loadHabit(habitDao: HabitDao, scheduleDao: HabitScheduleDao, id: String): HabitWithSchedules? {
    val habit = habitDao.get(id) ?: return null
    return HabitWithSchedules(habit.toDomain(), scheduleDao.getForHabit(id).map { it.toDomain() })
}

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

class RoomHabitRepository(
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : HabitRepository {

    override fun observeHabits(): Flow<List<HabitWithSchedules>> =
        combine(habitDao.observeAll(), scheduleDao.observeAll(), ::combineHabits)

    override suspend fun archive(habitId: String): HabitWriteResult = tx.inTransaction {
        val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
        if (habit.archivedOn != null) return@inTransaction HabitWriteResult.AlreadyArchived
        val now = dates.nowMillis()
        habitDao.upsert(habit.copy(archivedOn = dates.currentDate(), sync = habit.sync.touched(now)))
        HabitWriteResult.Ok
    }

    override suspend fun reschedule(habitId: String, days: Set<DayOfWeek>): HabitWriteResult {
        if (days.isEmpty()) return HabitWriteResult.Invalid
        return tx.inTransaction {
            val habit = habitDao.get(habitId) ?: return@inTransaction HabitWriteResult.UnknownHabit
            if (habit.archivedOn != null) return@inTransaction HabitWriteResult.AlreadyArchived
            val today = dates.currentDate()
            val now = dates.nowMillis()
            val id = scheduleId(habitId, today)
            val existing = scheduleDao.getForHabit(habitId).firstOrNull { it.effectiveFrom == today }
            scheduleDao.upsert(
                HabitScheduleEntity(
                    id = id,
                    habitId = habitId,
                    effectiveFrom = today,
                    daysOfWeek = days,
                    sync = existing?.sync?.touched(now) ?: SyncColumns.new(now),
                ),
            )
            HabitWriteResult.Ok
        }
    }
}

/**
 * Escribe (o tumba) el registro de un hábito en un día reutilizando siempre la misma fila
 * (id determinista): marcar, desmarcar y volver a marcar nunca duplica XP.
 */
private suspend fun writeLog(
    logDao: HabitLogDao,
    item: HabitWithSchedules,
    date: LocalDate,
    done: Boolean,
    fromReview: Boolean,
    now: Long,
) {
    val existing = logDao.find(item.habit.id, date)
    when {
        done && (existing == null || existing.sync.isDeleted) -> logDao.upsert(
            HabitLogEntity(
                id = logId(item.habit.id, date),
                habitId = item.habit.id,
                localDate = date,
                xpAwarded = xpFor(item.habit.type),
                areaAtLog = item.habit.area,
                loggedFromReview = fromReview,
                sync = existing?.sync?.touched(now, deleted = false) ?: SyncColumns.new(now),
            ),
        )
        !done && existing != null && !existing.sync.isDeleted ->
            logDao.upsert(existing.copy(sync = existing.sync.touched(now, deleted = true)))
        else -> Unit // Ya estaba así: no se toca la fila.
    }
}

class RoomHabitLogRepository(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val logDao: HabitLogDao,
    private val reviewDao: MorningReviewDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : HabitLogRepository {

    override fun observeLogs(): Flow<List<HabitLog>> =
        logDao.observeActive().map { list -> list.map { it.toDomain() } }

    override suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult = tx.inTransaction {
        val item = loadHabit(habitDao, scheduleDao, habitId) ?: return@inTransaction LogResult.UnknownHabit
        val today = dates.currentDate()
        val reviewed = profileDao.get()
            ?.let { reviewDao.find(it.id, date) }
            ?.takeIf { !it.sync.isDeleted }
            ?.let { setOf(date) }
            .orEmpty()
        val check = checkLog(item, date, today, reviewed)
        if (check != LogCheck.OK) return@inTransaction LogResult.Rejected(check)
        writeLog(logDao, item, date, done, fromReview = false, now = dates.nowMillis())
        LogResult.Ok
    }
}

class RoomMorningReviewRepository(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val logDao: HabitLogDao,
    private val reviewDao: MorningReviewDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : MorningReviewRepository {

    override fun observeReviews(): Flow<List<MorningReview>> =
        reviewDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun confirm(draft: ReviewDraft): ReviewResult = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction ReviewResult.NoProfile
        // Revalidación con el hoy vigente AHORA, no con el de cuando se abrió la pantalla.
        val today = dates.currentDate()
        val existing = reviewDao.find(profile.id, draft.target)
        val availability = reviewAvailability(
            target = draft.target,
            today = today,
            profileStart = profile.startDate,
            alreadyReviewed = existing != null && !existing.sync.isDeleted,
        )
        if (availability != ReviewAvailability.AVAILABLE) {
            return@inTransaction ReviewResult.Rejected(availability)
        }

        val habits = combineHabits(habitDao.getAll(), scheduleDao.getAll()).associateBy { it.habit.id }
        val activeLogs = logDao.getActiveOn(draft.target).map { it.habitId }.toSet()
        val changes = reviewCorrections(draft.initiallyDoneHabitIds, draft.doneHabitIds)
        val now = dates.nowMillis()

        // Altas: solo hábitos programados ese día (misma regla que en Hoy).
        for (id in changes.toAdd) {
            val item = habits[id] ?: continue
            if (checkLog(item, draft.target, today, reviewedDates = emptySet()) != LogCheck.OK) continue
            writeLog(logDao, item, draft.target, done = true, fromReview = true, now = now)
        }
        // Bajas: cualquier registro activo de ese día, aunque el hábito se archivara después
        // (el usuario lo vio en la revisión y puede retirarlo; la ventana ya se validó arriba).
        for (id in changes.toRemove) {
            val item = habits[id] ?: continue
            if (id !in activeLogs) continue
            writeLog(logDao, item, draft.target, done = false, fromReview = true, now = now)
        }

        reviewDao.upsert(
            MorningReviewEntity(
                id = reviewId(profile.id, draft.target),
                profileId = profile.id,
                localDate = draft.target,
                sleepHours = normalizeSleepHours(draft.sleepHours),
                memorableMoment = normalizeMoment(draft.memorableMoment),
                sync = existing?.sync?.touched(now, deleted = false) ?: SyncColumns.new(now),
            ),
        )
        ReviewResult.Ok
    }
}
