package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.SnoozeResult
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Botones de la notificación de un hábito (D-029). Escriben por la misma ruta que Hoy, en los datos
 * del modo activo (D-019), y después reprograman los avisos.
 */
class ReminderActions(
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
     * `+10 MIN`: mueve solo la hora de [habitId] en el plan de [date], en una transacción del
     * repositorio (`snoozePlan`, hasta las 23:50 y nunca hacia atrás). Si ya no cabe otra hora hoy,
     * no cambia nada: [SnoozeResult.Refused] con `TOO_LATE`.
     */
    suspend fun snooze(habitId: String, date: LocalDate): SnoozeResult {
        val now = reminders.currentInstant().toLocalDateTime(zone()).time
        return plans.snooze(habitId, date, now).also { reminders() }
    }
}
