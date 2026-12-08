package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.MorningReviewEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.repository.MorningReviewRepository
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.checkLog
import com.isiteki.app.domain.rules.normalizeMoment
import com.isiteki.app.domain.rules.normalizeSleepHours
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.reviewCorrections
import com.isiteki.app.domain.rules.reviewId
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Implementación Room. Las reglas las decide `domain`; aquí solo se aplican dentro de
// transacciones y se traducen a filas con columnas de sync (D-001).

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
