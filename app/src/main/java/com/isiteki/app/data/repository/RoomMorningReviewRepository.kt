package com.isiteki.app.data.repository

import com.isiteki.app.data.local.DayNoteDao
import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitDayPlanDao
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
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.isValidMood
import com.isiteki.app.domain.rules.normalizeSleepHours
import com.isiteki.app.domain.rules.planReviewWrites
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.reviewCorrections
import com.isiteki.app.domain.rules.reviewId
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

// Implementación Room. Las reglas las decide `domain`; aquí solo se aplican dentro de
// transacciones y se traducen a filas con columnas de sync (D-001).

class RoomMorningReviewRepository(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val logDao: HabitLogDao,
    private val reviewDao: MorningReviewDao,
    private val planDao: HabitDayPlanDao,
    private val dayNoteDao: DayNoteDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
    private val milestones: MilestoneLedger,
) : MorningReviewRepository {

    override fun observeReviews(): Flow<List<MorningReview>> =
        reviewDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun confirm(draft: ReviewDraft): ReviewResult = try {
        tx.inTransaction { confirmInTransaction(draft) }
    } catch (e: ReviewWindowClosed) {
        ReviewResult.Rejected(e.reason)
    }

    /**
     * Una sola fecha (`today`) para validar, evaluar los hitos y escribir; el reloj se vuelve a leer
     * solo al final, como última operación antes de confirmar (una medianoche a mitad lo deshace todo).
     */
    private suspend fun confirmInTransaction(draft: ReviewDraft): ReviewResult {
        val profile = profileDao.get() ?: return ReviewResult.NoProfile
        // El ánimo es obligatorio (D-035): la pantalla no deja confirmar sin él, y aquí se revalida.
        if (!isValidMood(draft.mood)) return ReviewResult.MissingMood
        // Revalidación con el hoy vigente AHORA, no con el de cuando se abrió la pantalla.
        val today = dates.currentDate()
        val existing = reviewDao.find(profile.id, draft.target)
        val availability = { day: LocalDate -> reviewAvailability(draft.target, day, profile.startDate, existing.isConfirmed()) }
        availability(today).let { if (it != ReviewAvailability.AVAILABLE) return ReviewResult.Rejected(it) }
        // Hitos antes y después de las correcciones, con la misma fecha (D-034).
        milestones.update(today, afterWrite = false)
        val now = dates.nowMillis()
        applyCorrections(draft, today, now)
        reviewDao.upsert(
            MorningReviewEntity(
                id = reviewId(profile.id, draft.target),
                profileId = profile.id,
                localDate = draft.target,
                sleepHours = normalizeSleepHours(draft.sleepHours),
                mood = draft.mood,
                // Columna sin uso desde la v7 (D-031): se conserva lo que hubiera, no se escribe nada nuevo.
                memorableMoment = existing?.memorableMoment,
                sync = existing?.sync?.touched(now, deleted = false) ?: SyncColumns.new(now),
            ),
        )
        // «Lo mejor del día» vive en `day_notes` (D-031), en la misma transacción.
        writeDayNote(dayNoteDao, draft.target, draft.bestOfDay)
        milestones.update(today, afterWrite = true)
        availability(dates.currentDate()).let { if (it != ReviewAvailability.AVAILABLE) throw ReviewWindowClosed(it) }
        return ReviewResult.Ok
    }

    /** Altas y bajas de la revisión: qué se aplica lo decide `domain` (planReviewWrites); aquí solo se escribe. */
    private suspend fun applyCorrections(draft: ReviewDraft, today: LocalDate, now: Long) {
        val writes = planReviewWrites(
            changes = reviewCorrections(draft.initiallyDoneHabitIds, draft.doneHabitIds),
            habits = combineHabits(habitDao.getAll(), scheduleDao.getAll()),
            activeLogIds = logDao.getActiveOn(draft.target).map { it.habitId }.toSet(),
            target = draft.target,
            today = today,
        )
        writes.toAdd.forEach { writeLog(logDao, planDao, it, draft.target, done = true, fromReview = true, now = now) }
        writes.toRemove.forEach { writeLog(logDao, planDao, it, draft.target, done = false, fromReview = true, now = now) }
    }

    /** Aborta la transacción para que Room la deshaga. */
    private class ReviewWindowClosed(val reason: ReviewAvailability) : RuntimeException()
}
