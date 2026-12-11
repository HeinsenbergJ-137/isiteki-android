package com.isiteki.app.debugtools

import com.isiteki.app.data.local.DayNoteDao
import com.isiteki.app.data.local.DayNoteEntity
import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitDayPlanDao
import com.isiteki.app.data.local.HabitDayPlanEntity
import com.isiteki.app.data.local.HabitEntity
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitLogEntity
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.local.LifeMarkDao
import com.isiteki.app.data.local.LifeMarkEntity
import com.isiteki.app.data.local.MonthPlanDao
import com.isiteki.app.data.local.MonthPlanEntity
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.MorningReviewEntity
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.repository.MilestoneLedger
import com.isiteki.app.data.repository.upsertSchedule
import com.isiteki.app.domain.model.DEFAULT_LIFE_HORIZON_YEARS
import com.isiteki.app.domain.rules.dayPlanId
import com.isiteki.app.domain.rules.logId
import com.isiteki.app.domain.rules.nextDay
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.reviewId
import com.isiteki.app.domain.time.DateProvider
import java.time.ZoneId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate

// Filas de un escenario de DEPURACIÓN (D-019). Solo en debug y solo contra la base de prueba: quien
// llama ya vació las tablas y abrió la transacción. Separado de Room para probarlo con la base falsa.

/** Las tablas que escribe un escenario y el libro de hitos que lo siembra. */
internal class ScenarioDaos(
    val profile: ProfileDao,
    val habit: HabitDao,
    val schedule: HabitScheduleDao,
    val log: HabitLogDao,
    val review: MorningReviewDao,
    val plan: HabitDayPlanDao,
    val dayNote: DayNoteDao,
    val monthPlan: MonthPlanDao,
    val ledger: MilestoneLedger,
    val lifeMark: LifeMarkDao,
) {
    companion object {
        fun of(db: IsitekiDatabase, dates: DateProvider) = ScenarioDaos(
            profile = db.profileDao(),
            habit = db.habitDao(),
            schedule = db.habitScheduleDao(),
            log = db.habitLogDao(),
            review = db.morningReviewDao(),
            plan = db.habitDayPlanDao(),
            dayNote = db.dayNoteDao(),
            monthPlan = db.monthPlanDao(),
            ledger = MilestoneLedger(
                db.profileDao(),
                db.habitDao(),
                db.habitScheduleDao(),
                db.habitLogDao(),
                db.morningReviewDao(),
                db.milestoneDao(),
                dates,
            ),
            lifeMark = db.lifeMarkDao(),
        )
    }
}

/**
 * Escribe [data] en las tablas vacías y **siembra los hitos con `data.today`** (D-034), en la
 * transacción de quien llama: lo que el escenario trae se guarda como ya celebrado antes de que la
 * fecha simulada cambie, y ningún observador lo siembra con la fecha anterior.
 */
internal suspend fun insertScenario(daos: ScenarioDaos, data: ScenarioData) {
    val profile = data.profile ?: return
    val profileId = randomId()
    daos.profile.insert(
        ProfileEntity(
            id = profileId,
            name = profile.name,
            startDate = profile.startDate,
            reviewTime = profile.reviewTime,
            birthDate = profile.birthDate,
            lifeHorizonYears = DEFAULT_LIFE_HORIZON_YEARS,
            sync = SyncColumns.new(millisAtNoon(profile.startDate)),
        ),
    )
    writeHabits(daos, data, profileId)
    data.logs.forEach {
        daos.log.upsert(
            HabitLogEntity(
                id = logId(it.habitId, it.localDate),
                habitId = it.habitId,
                localDate = it.localDate,
                minutes = it.minutes,
                areaAtLog = it.areaAtLog,
                loggedFromReview = false,
                // Marcado a su hora: el historial de un escenario nunca cuenta como tarde.
                sync = SyncColumns.new(millisAtNoon(it.localDate)),
            ),
        )
    }
    writeMonthData(daos, data)
    data.lifeMarks.forEach { daos.lifeMark.upsert(LifeMarkEntity(it.id, profileId, it.date, it.label, millisAtNoon(data.today))) }
    data.reviews.forEach {
        daos.review.upsert(
            MorningReviewEntity(
                id = reviewId(profileId, it.reviewedDate),
                profileId = profileId,
                localDate = it.reviewedDate,
                sleepHours = it.sleepHours,
                sync = SyncColumns.new(millisAtNoon(it.reviewedDate.nextDay())),
            ),
        )
    }
    daos.ledger.update(data.today, afterWrite = false)
}

private suspend fun writeHabits(daos: ScenarioDaos, data: ScenarioData, profileId: String) = data.habits.forEach { item ->
    val h = item.habit
    daos.habit.upsert(
        HabitEntity(
            id = h.id,
            profileId = profileId,
            title = h.title,
            area = h.area,
            type = h.type,
            minutes = h.minutes,
            templateKey = h.templateKey,
            sortOrder = h.sortOrder,
            createdOn = h.createdOn,
            archivedOn = h.archivedOn,
            startTime = h.startTime,
            sync = SyncColumns.new(millisAtNoon(h.createdOn)),
        ),
    )
    item.schedules.forEach { upsertSchedule(daos.schedule, h.id, it.effectiveFrom, it.cadence, millisAtNoon(it.effectiveFrom)) }
}

/** Planes del día, «lo mejor del día» y planes del mes del escenario (Fase 6). */
private suspend fun writeMonthData(daos: ScenarioDaos, data: ScenarioData) {
    data.dayPlans.forEach {
        daos.plan.upsert(
            HabitDayPlanEntity(
                id = dayPlanId(it.habitId, it.localDate),
                habitId = it.habitId,
                localDate = it.localDate,
                startTime = it.startTime,
                clearTime = it.clearTime,
                minutes = it.minutes,
                skipped = it.skipped,
                sync = SyncColumns.new(millisAtNoon(it.localDate)),
            ),
        )
    }
    data.dayNotes.forEach { daos.dayNote.upsert(DayNoteEntity(it.date, it.bestOfDay)) }
    data.monthPlans.forEach { daos.monthPlan.upsert(MonthPlanEntity.of(it)) }
}

private fun millisAtNoon(date: LocalDate): Long =
    date.toJavaLocalDate().atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
