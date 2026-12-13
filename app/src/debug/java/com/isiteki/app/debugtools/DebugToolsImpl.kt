package com.isiteki.app.debugtools

import android.content.Context
import com.isiteki.app.AppContainer
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.local.RoomTransactionRunner
import com.isiteki.app.data.mode.DataMode
import com.isiteki.app.data.reminders.LockedBootAlarms
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.domain.rules.ALARM_RING_MINUTES
import com.isiteki.app.domain.rules.MASTERY_HOURS
import com.isiteki.app.domain.rules.ProgressSnapshot
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.ringsAsAlarm
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.reminders.LockedBootReceiver
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/** En debug, las herramientas de DEPURACIÓN existen (D-019). */
fun createDebugTools(container: AppContainer, context: Context): DebugTools? = DebugToolsImpl(container, context.applicationContext)

/**
 * Modo prueba, fecha simulada, escenarios y reinicio de los datos reales. Todo lo que escribe
 * comprueba antes la base activa: los escenarios y la fecha simulada solo con la de prueba, el
 * reinicio solo con la real. Si no, lanza un error.
 */
private class DebugToolsImpl(private val container: AppContainer, private val context: Context) : DebugTools {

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
        writeScenario(container.database, data, container.dateProvider)
        container.preferences.clear()
        setOffset(realToday.daysUntil(data.today))
    }

    override suspend fun resetRealData() {
        check(container.mode == DataMode.REAL && container.database.openHelper.databaseName == IsitekiDatabase.NAME) {
            "Reiniciar mis datos solo funciona con el modo prueba apagado"
        }
        resetRealDataSteps(
            account = container.accountRepository,
            clearTables = { withContext(Dispatchers.IO) { container.database.clearAllTables() } },
            clearPreferences = { container.preferences.clear() },
            clearBootAlarms = { LockedBootAlarms(context, LockedBootReceiver::class.java).clearAll() },
        )
    }

    override suspend fun upcomingReminders(): List<Reminder> = container.rescheduleReminders.upcoming()

    /** Lo muestra sin tocar las alarmas: a su hora vuelve a sonar. */
    override suspend fun fireNextReminder(): Reminder? = upcomingReminders().firstOrNull()?.also {
        container.reminderNotifier.show(it)
        // Como al sonar de verdad: una alarma se calla a los `ALARM_RING_MINUTES` (D-042).
        if (ringsAsAlarm(it)) container.reminderScheduler.scheduleQuiet(it.id, ALARM_RING_MINUTES.minutes)
    }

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
 * Tablas que vacía un escenario, hijas antes que padres por las claves foráneas. Tiene que estar
 * **cada** tabla del esquema: `ScenarioTablesTest` la compara con el JSON exportado (Codex 8.2, hallazgo 8).
 */
internal val SCENARIO_TABLES = listOf(
    "habit_day_plans", "habit_logs", "habit_schedules", "morning_reviews", "habits", "tasks", "profiles", "future_self",
    "month_plans", "day_notes", "milestones", "milestone_seeds", "life_marks",
)

/**
 * Vacía la base de prueba y escribe el escenario directamente en Room, sin pasar por la ventana de
 * registro, **en una sola transacción**: si la carga falla o se cancela, el escenario anterior sigue
 * entero. Los hitos se siembran con `data.today` en la misma transacción, antes de publicar el
 * escenario y la fecha simulada (D-034). Esta vía de escritura solo existe en debug y solo contra la
 * base de prueba.
 */
private suspend fun writeScenario(database: IsitekiDatabase, data: ScenarioData, dates: DateProvider) {
    check(database.openHelper.databaseName == IsitekiDatabase.TEST_NAME) { "Escenarios solo en la base de prueba" }
    RoomTransactionRunner(database).inTransaction {
        SCENARIO_TABLES.forEach { database.openHelper.writableDatabase.execSQL("DELETE FROM `$it`") }
        insertScenario(ScenarioDaos.of(database, dates), data)
    }
}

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

/**
 * Pasos de «Reiniciar mis datos» (O-015.14): primero sale de la cuenta, lo que borra la sesión y el
 * cursor de sincronización. Si no, el perfil nuevo se ligaría a la cuenta anterior con el cursor ya
 * avanzado y no bajaría sus tareas. Las tareas de la nube se quedan: se pueden recuperar al entrar.
 */
internal suspend fun resetRealDataSteps(
    account: AccountRepository,
    clearTables: suspend () -> Unit,
    clearPreferences: suspend () -> Unit,
    clearBootAlarms: () -> Unit,
) {
    account.signOut()
    clearTables()
    clearPreferences()
    // Las copias de las alarmas fuertes para el arranque bloqueado (O-008) también son datos reales.
    clearBootAlarms()
}
