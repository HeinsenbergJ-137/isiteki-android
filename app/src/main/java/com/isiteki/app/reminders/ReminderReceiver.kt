package com.isiteki.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.isiteki.app.AppContainer
import com.isiteki.app.IsitekiApp
import com.isiteki.app.data.reminders.ReminderIntents
import com.isiteki.app.data.remote.SyncAlarm
import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.SnoozeResult
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.repository.TaskSchedule
import com.isiteki.app.domain.rules.ALARM_RING_MINUTES
import com.isiteki.app.domain.rules.ReminderTarget
import com.isiteki.app.domain.rules.SnoozeCheck
import com.isiteki.app.domain.rules.TASK_ALREADY_DONE_TEXT
import com.isiteki.app.domain.rules.TASK_DONE_TEXT
import com.isiteki.app.domain.rules.habitDoneConfirmation
import com.isiteki.app.domain.rules.ringsAsAlarm
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Receptor de los avisos (D-029): muestra el aviso al sonar su alarma, atiende `HECHO` y `+10 MIN`, y
 * después lo reprograma todo. No es exportado: solo llegan las alarmas y botones de la propia app.
 *
 * Usa el contenedor del modo activo (D-019): `IsitekiApp` lo elige al arrancar el proceso, así que con
 * el modo prueba lee y escribe solo la base de prueba, con su fecha simulada. Un aviso de otros datos
 * (otro modo) no se encuentra al comprobarlo y no se muestra.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as IsitekiApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                handle(container, intent)
                container.rescheduleReminders()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Aviso no atendido: ${intent.action}", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(c: AppContainer, intent: Intent) {
        // Sincronización de fondo (D-044): baja lo que llegó de la nube; después se reprograma todo.
        if (intent.action == SyncAlarm.ACTION) {
            c.syncTasks.run()
            return
        }
        val id = intent.getStringExtra(ReminderIntents.EXTRA_ID) ?: return
        if (intent.action == ReminderIntents.ACTION_QUIET) return c.reminderNotifier.quiet(id)
        // Un botón de otros datos (se cambió de modo con el aviso en la bandeja, D-019) no escribe.
        val buttonMode = intent.getStringExtra(ReminderIntents.EXTRA_MODE)
        if (intent.action != ReminderIntents.ACTION_FIRE && buttonMode != null &&
            buttonMode != c.mode.name
        ) {
            return c.reminderNotifier.cancel(id)
        }
        val date = intent.getStringExtra(ReminderIntents.EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val habitId = intent.getStringExtra(ReminderIntents.EXTRA_HABIT)
        val taskId = intent.getStringExtra(ReminderIntents.EXTRA_TASK)
        if (taskId != null && intent.action != ReminderIntents.ACTION_FIRE) return handleTask(c, intent, id, date, taskId)
        when (intent.action) {
            // Se comprueba contra los datos y el reloj de ahora: registrado o revisado después, movido
            // a otra hora, de otro día o de otro modo de datos, ya no suena.
            ReminderIntents.ACTION_FIRE -> {
                val at = intent.getLongExtra(ReminderIntents.EXTRA_AT, NO_INSTANT).takeIf { it != NO_INSTANT } ?: return
                val mode = intent.getStringExtra(ReminderIntents.EXTRA_MODE) ?: return
                val reminder = c.rescheduleReminders.findDelivery(id, date, Instant.fromEpochMilliseconds(at), mode) ?: return
                c.reminderNotifier.show(reminder)
                // Una alarma suena como mucho `ALARM_RING_MINUTES` (D-042); después queda callada en la bandeja.
                if (ringsAsAlarm(reminder)) c.reminderScheduler.scheduleQuiet(id, ALARM_RING_MINUTES.minutes)
            }
            ReminderIntents.ACTION_DONE -> {
                if (habitId == null) return
                // Los minutos son los que congeló el registro, no los del aviso (pueden haber cambiado).
                val text = when (val result = c.reminderActions.done(habitId, date)) {
                    is DoneResult.Created -> habitDoneConfirmation(result.minutes)
                    DoneResult.AlreadyDone -> habitDoneConfirmation(null)
                    else -> null
                }
                val title = intent.getStringExtra(ReminderIntents.EXTRA_TITLE).orEmpty()
                if (text != null) c.reminderNotifier.showDone(id, title, text, date) else c.reminderNotifier.cancel(id)
            }
            ReminderIntents.ACTION_SNOOZE -> {
                val result = habitId?.let { c.reminderActions.snooze(it, date) }
                val current = if (result == SnoozeResult.Refused(SnoozeCheck.TOO_LATE)) c.rescheduleReminders.find(id, date) else null
                // Ya no cabe otra hora hoy: se conserva la hora y queda `HECHO`.
                if (current != null) c.reminderNotifier.show(current, snoozeRefused = true) else c.reminderNotifier.cancel(id)
            }
        }
    }

    /**
     * Botones del aviso de una tarea (D-041). Todo se revalida al escribir: una tarea borrada, movida
     * o ya hecha no cambia, y un segundo `HECHO` solo confirma.
     */
    private suspend fun handleTask(c: AppContainer, intent: Intent, id: String, date: LocalDate, taskId: String) {
        val title = intent.getStringExtra(ReminderIntents.EXTRA_TITLE).orEmpty()
        val time = intent.getStringExtra(ReminderIntents.EXTRA_TIME)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        // Sin la hora anunciada no se sabe a qué programación responde el botón: no se toca nada.
        if (time == null) return c.reminderNotifier.cancel(id)
        val announced = TaskSchedule(date, time)
        when (intent.action) {
            ReminderIntents.ACTION_DONE -> when (c.reminderActions.taskDone(taskId, announced)) {
                is TaskResult.Ok -> c.reminderNotifier.showDone(id, title, TASK_DONE_TEXT, date, ReminderTarget.TASKS)
                is TaskResult.Unchanged -> c.reminderNotifier.showDone(id, title, TASK_ALREADY_DONE_TEXT, date, ReminderTarget.TASKS)
                else -> c.reminderNotifier.cancel(id)
            }
            ReminderIntents.ACTION_SNOOZE -> {
                val refused = c.reminderActions.taskSnooze(taskId, announced) == TaskResult.Locked
                // Ya no cabe otra hora hoy y el aviso sigue vigente: se conserva la hora y queda `HECHO`.
                val current = if (refused) c.rescheduleReminders.find(id, date) else null
                if (current != null) c.reminderNotifier.show(current, snoozeRefused = true) else c.reminderNotifier.cancel(id)
            }
        }
    }

    private companion object {
        const val TAG = "IsitekiReminders"
        const val NO_INSTANT = Long.MIN_VALUE
    }
}
