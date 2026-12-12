package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.SnoozeResult
import com.isiteki.app.domain.repository.TaskRepository
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.repository.TaskSchedule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Botones de la notificación de un hábito (D-029) y de una tarea (D-041). Escriben por la misma ruta que Hoy, en los datos
 * del modo activo (D-019), y después reprograman los avisos.
 */
class ReminderActions(
    private val plans: DayPlanRepository,
    private val logs: HabitLogRepository,
    private val tasks: TaskRepository,
    private val reminders: RescheduleReminders,
    private val zone: () -> TimeZone,
) {
    /**
     * `HECHO`: registra [habitId] en [date] como al marcarlo en Hoy (`checkLog` y minutos efectivos
     * del día, que congela el repositorio). El resultado dice si lo creó y con cuántos minutos: la
     * confirmación usa esos, no los del aviso, que pueden haber cambiado (`habitDoneConfirmation`).
     */
    suspend fun done(habitId: String, date: LocalDate): DoneResult = logs.markDone(habitId, date).also { reminders() }

    /**
     * `+10 MIN`: mueve solo la hora de [habitId] en el plan de [date], en una transacción del
     * repositorio (`snoozePlan`, hasta las 23:50 y nunca hacia atrás). Si ya no cabe otra hora hoy,
     * no cambia nada: [SnoozeResult.Refused] con `TOO_LATE`.
     */
    suspend fun snooze(habitId: String, date: LocalDate): SnoozeResult {
        val now = reminders.currentInstant().toLocalDateTime(zone()).time
        return plans.snooze(habitId, date, now).also { reminders() }
    }

    /**
     * `HECHO` del aviso de una tarea que anunciaba [announced]: la completa hoy solo si sigue
     * programada así. Un segundo toque devuelve [TaskResult.Unchanged]; si se movió, [TaskResult.Stale];
     * borrada, [TaskResult.NotFound]. Ninguno de esos escribe.
     */
    suspend fun taskDone(taskId: String, announced: TaskSchedule): TaskResult =
        tasks.completeFromReminder(taskId, announced).also { reminders() }

    /**
     * `+10 MIN` del aviso de una tarea que anunciaba [announced]: mueve solo su hora si sigue así y es
     * de hoy. La hora local se lee dentro de la transacción. Aviso antiguo o segundo toque:
     * [TaskResult.Stale]; sin otra hora posible hoy: [TaskResult.Locked].
     */
    suspend fun taskSnooze(taskId: String, announced: TaskSchedule): TaskResult =
        tasks.snooze(taskId, announced) { reminders.currentInstant().toLocalDateTime(zone()).time }.also { reminders() }
}
