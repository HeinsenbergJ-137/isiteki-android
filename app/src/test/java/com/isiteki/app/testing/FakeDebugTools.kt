package com.isiteki.app.testing

import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.ReminderKind
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalTime

/** Herramientas de DEPURACIÓN en memoria: avisos fijos, enfoque de 1 minuto y el hito simulado. */
class FakeDebugTools : DebugTools {
    var list = listOf(
        Reminder("habit|h|2026-12-09", Instant.fromEpochSeconds(1), ReminderKind.HABIT, dec(9), LocalTime(7, 0), "Entrenar · 07:00"),
        Reminder("evening|2026-12-09", Instant.fromEpochSeconds(2), ReminderKind.EVENING, dec(9), LocalTime(21, 0), "Hoy aún no cuenta."),
    )
    var fired = 0

    override val isTestMode = true
    override val scenarios = emptyList<ScenarioInfo>()

    override fun observeOffsetDays(): Flow<Int> = flowOf(0)

    override suspend fun shiftDays(delta: Int) = Unit

    override suspend fun resetSimulatedDate() = Unit

    override suspend fun loadScenario(id: String) = Unit

    override suspend fun resetRealData() = Unit

    override suspend fun upcomingReminders(): List<Reminder> = list

    override suspend fun fireNextReminder(): Reminder? = list.firstOrNull()?.also { fired++ }

    val oneMinute = MutableStateFlow(false)

    override fun observeOneMinuteFocus(): Flow<Boolean> = oneMinute

    override suspend fun setOneMinuteFocus(enabled: Boolean) {
        oneMinute.value = enabled
    }

    val simulated = MutableStateFlow<Milestone?>(null)

    override suspend fun simulateMilestone(type: MilestoneType) {
        simulated.value = Milestone(type, if (type == MilestoneType.STREAK) 30 else 2, null, dec(9))
    }

    override fun observeSimulatedMilestone(): Flow<Milestone?> = simulated

    override fun clearSimulatedMilestone() {
        simulated.value = null
    }
}
