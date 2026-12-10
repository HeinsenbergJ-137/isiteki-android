package com.isiteki.app.debugtools

import android.content.Context
import com.isiteki.app.AppContainer
import com.isiteki.app.data.local.DayNoteEntity
import com.isiteki.app.data.local.HabitDayPlanEntity
import com.isiteki.app.data.local.HabitEntity
import com.isiteki.app.data.local.HabitLogEntity
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.local.MonthPlanEntity
import com.isiteki.app.data.local.MorningReviewEntity
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.RoomTransactionRunner
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.mode.DataMode
import com.isiteki.app.data.repository.upsertSchedule
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.DEFAULT_LIFE_HORIZON_YEARS
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.domain.rules.MASTERY_HOURS
import com.isiteki.app.domain.rules.ProgressSnapshot
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.dayPlanId
import com.isiteki.app.domain.rules.logId
import com.isiteki.app.domain.rules.nextDay
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.reviewId
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toJavaLocalDate

/** En debug, las herramientas de DEPURACIÓN existen (D-019). */
fun createDebugTools(container: AppContainer, context: Context): DebugTools? = DebugToolsImpl(container)

/**
 * Modo prueba, fecha simulada, escenarios y reinicio de los datos reales. Todo lo que escribe
 * comprueba antes la base activa: los escenarios y la fecha simulada solo con la de prueba, el
 * reinicio solo con la real. Si no, lanza un error.
 */
private class DebugToolsImpl(private val container: AppContainer) : DebugTools {

    override val isTestMode: Boolean get() = container.mode == DataMode.TEST

    override val scenarios: List<ScenarioInfo> = Scenarios.all.map { it.info }

    override fun observeOffsetDays(): Flow<Int> = container.preferences.simulatedOffsetDays

    override suspend fun shiftDays(delta: Int) {
        requireTestDatabase()
        setOffset(container.preferences.simulatedOffsetDays.first() + delta)
    }

    override suspend fun resetSimulatedDate() {
        requireTestDatabase()
        setOffset(0)
    }

    override suspend fun loadScenario(id: String) {
        requireTestDatabase()
        val realToday = container.dateProvider.realDate()
        val data = Scenarios.byId(id).build(realToday)
        writeScenario(container.database, data)
        container.preferences.clear()
        setOffset(realToday.daysUntil(data.today))
    }

    override suspend fun resetRealData() {
        check(container.mode == DataMode.REAL && container.database.openHelper.databaseName == IsitekiDatabase.NAME) {
            "Reiniciar mis datos solo funciona con el modo prueba apagado"
        }
        withContext(Dispatchers.IO) { container.database.clearAllTables() }
        container.preferences.clear()
    }

    override suspend fun upcomingReminders(): List<Reminder> = container.rescheduleReminders.upcoming()

    /** Lo muestra sin tocar las alarmas: a su hora vuelve a sonar. */
    override suspend fun fireNextReminder(): Reminder? = upcomingReminders().firstOrNull()?.also { container.reminderNotifier.show(it) }

    override fun observeOneMinuteFocus(): Flow<Boolean> = container.focusStore.observeOneMinute()

    override suspend fun setOneMinuteFocus(enabled: Boolean) = container.focusStore.setOneMinute(enabled)

    private val simulated = MutableStateFlow<Milestone?>(null)

    override suspend fun simulateMilestone(type: MilestoneType) {
        val j = container.journalRepository.observe().first()
        simulated.value = sampleMilestone(type, computeProgress(j.habits, j.logs, j.reviews, j.today), j.today)
    }

    override fun observeSimulatedMilestone(): Flow<Milestone?> = simulated

    override fun clearSimulatedMilestone() {
        simulated.value = null
    }

    private suspend fun setOffset(days: Int) {
        container.preferences.setSimulatedOffsetDays(days)
        container.dateProvider.setOffsetDays(days)
    }

    private fun requireTestDatabase() {
        check(container.mode == DataMode.TEST && container.database.openHelper.databaseName == IsitekiDatabase.TEST_NAME) {
            "Los escenarios y la fecha simulada solo funcionan con la base de prueba"
        }
    }
}

/**
 * Vacía la base de prueba y escribe el escenario directamente en Room, sin pasar por la ventana de
 * registro, **en una sola transacción**: si la carga falla o se cancela, el escenario anterior sigue
 * entero. Esta vía de escritura solo existe en debug y solo contra la base de prueba.
 */
private suspend fun writeScenario(database: IsitekiDatabase, data: ScenarioData) {
    check(database.openHelper.databaseName == IsitekiDatabase.TEST_NAME) { "Escenarios solo en la base de prueba" }
    RoomTransactionRunner(database).inTransaction {
        // Hijas antes que padres, por las claves foráneas.
        listOf(
            "habit_day_plans", "habit_logs", "habit_schedules", "morning_reviews", "habits", "profiles", "future_self",
            "month_plans", "day_notes", "milestones", "milestone_seeds",
        )
            .forEach { database.openHelper.writableDatabase.execSQL("DELETE FROM `$it`") }
        val profile = data.profile ?: return@inTransaction
        val profileId = randomId()
        val created = millisAtNoon(profile.startDate)
        database.profileDao().insert(
            ProfileEntity(
                id = profileId,
                name = profile.name,
                startDate = profile.startDate,
                reviewTime = profile.reviewTime,
                birthDate = profile.birthDate,
                lifeHorizonYears = DEFAULT_LIFE_HORIZON_YEARS,
                sync = SyncColumns.new(created),
            ),
        )
        data.habits.forEach { item ->
            val h = item.habit
            database.habitDao().upsert(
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
            item.schedules.forEach {
                upsertSchedule(database.habitScheduleDao(), h.id, it.effectiveFrom, it.cadence, millisAtNoon(it.effectiveFrom))
            }
        }
        data.logs.forEach {
            database.habitLogDao().upsert(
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
        writeMonthData(database, data)
        data.reviews.forEach {
            database.morningReviewDao().upsert(
                MorningReviewEntity(
                    id = reviewId(profileId, it.reviewedDate),
                    profileId = profileId,
                    localDate = it.reviewedDate,
                    sleepHours = it.sleepHours,
                    sync = SyncColumns.new(millisAtNoon(it.reviewedDate.nextDay())),
                ),
            )
        }
    }
}

/** Planes del día, «lo mejor del día» y planes del mes del escenario (Fase 6). */
private suspend fun writeMonthData(database: IsitekiDatabase, data: ScenarioData) {
    data.dayPlans.forEach {
        database.habitDayPlanDao().upsert(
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
    data.dayNotes.forEach { database.dayNoteDao().upsert(DayNoteEntity(it.date, it.bestOfDay)) }
    data.monthPlans.forEach { database.monthPlanDao().upsert(MonthPlanEntity.of(it)) }
}

private fun millisAtNoon(date: LocalDate): Long =
    date.toJavaLocalDate().atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/**
 * Hito de ejemplo de `Simular hito`: el nivel global y el de Cuerpo actuales (al menos el 2), `30 DÍAS`
 * de racha y DOMINIO en Mente.
 */
private fun sampleMilestone(type: MilestoneType, progress: ProgressSnapshot, today: LocalDate): Milestone = when (type) {
    MilestoneType.GLOBAL_LEVEL -> Milestone(type, progress.global.level.coerceAtLeast(2), null, today)
    MilestoneType.AREA_LEVEL -> Milestone(type, progress.areas.getValue(Area.BODY).level.coerceAtLeast(2), Area.BODY, today)
    MilestoneType.STREAK -> Milestone(type, 30, null, today)
    MilestoneType.MASTERY -> Milestone(type, MASTERY_HOURS, Area.MIND, today)
}
