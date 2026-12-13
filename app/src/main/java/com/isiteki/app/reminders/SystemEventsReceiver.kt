package com.isiteki.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.isiteki.app.IsitekiApp
import com.isiteki.app.data.reminders.LockedBootAlarms
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Reprograma los avisos (D-029) cuando el sistema los borra o los descoloca: reinicio, cambio de
 * hora o de zona, actualización de la app y concesión de «Avisos puntuales». Es exportado porque
 * esas emisiones vienen del sistema; cualquier otra acción se ignora, y lo único que hace es
 * recalcular con los datos del modo activo (D-019).
 */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val container = (context.applicationContext as IsitekiApp).container
        // Hora o zona nuevas: «hoy» se relee antes de calcular.
        container.dateProvider.refresh()
        val pending = goAsync()
        container.appScope.launch {
            try {
                rescheduleThenRetireLocked(
                    reschedule = { container.rescheduleReminders() },
                    retireLocked = { LockedBootAlarms(context, LockedBootReceiver::class.java).cancelAll() },
                    booted = intent.action == Intent.ACTION_BOOT_COMPLETED,
                )
                // Tras reiniciar o cambiar la hora: la notificación y la alarma del enfoque (D-032).
                container.focusSync.republish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudieron reprogramar los avisos", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "IsitekiReminders"
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            // AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (Android 12+).
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}

/**
 * Reprograma los avisos y, tras un arranque ([booted]), quita las alarmas armadas antes del desbloqueo
 * (O-008) solo si las normales se programaron: si [reschedule] falla, lanza y las de arranque siguen armadas.
 */
internal suspend fun rescheduleThenRetireLocked(reschedule: suspend () -> Unit, retireLocked: () -> Unit, booted: Boolean) {
    reschedule()
    if (booted) retireLocked()
}
