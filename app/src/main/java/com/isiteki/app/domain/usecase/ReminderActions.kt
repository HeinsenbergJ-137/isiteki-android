package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.PlanResult
import com.isiteki.app.domain.rules.snoozePlan
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Botones de la notificación de un hábito (D-029). Escriben por la misma ruta que Hoy, en los datos
 * del modo activo (D-019), y después reprograman los avisos.
 */
class ReminderActions(
    private val journal: JournalRepository,
    private val plans: DayPlanRepository,
    private val logs: HabitLogRepository,
    private val reminders: RescheduleReminders,
    private val zone: () -> TimeZone,
) {
    /**
     * `HECHO`: registra [habitId] en [date] como al marcarlo en Hoy (`checkLog` y minutos efectivos
     * del día, que congela el repositorio).
     */
    suspend fun done(habitId: String, date: LocalDate): LogResult = logs.setDone(habitId, date, done = true).also { reminders() }

    /**
     * `+10 MIN`: mueve la hora de [habitId] en el plan de [date] ([snoozePlan], hasta las 23:50). `null`
     * si el hábito ya no existe o ese día no tiene hora.
     */
    suspend fun snooze(habitId: String, date: LocalDate): PlanResult? {
        val item = journal.observe().first().habits.firstOrNull { it.habit.id == habitId } ?: return null
        val current = plans.observePlans().first().firstOrNull { it.habitId == habitId && it.localDate == date }
        val now = reminders.currentInstant().toLocalDateTime(zone()).time
        val plan = snoozePlan(item, current, date, now) ?: return null
        return plans.save(plan).also { reminders() }
    }
}
