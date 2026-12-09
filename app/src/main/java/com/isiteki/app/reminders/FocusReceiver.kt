package com.isiteki.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.isiteki.app.AppContainer
import com.isiteki.app.IsitekiApp
import com.isiteki.app.data.focus.FocusIntents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Receptor del enfoque (D-032): la alarma de fin y los botones `PAUSAR`/`SEGUIR`, `HECHO` y `+5 MIN`
 * de sus notificaciones. No es exportado. Usa el contenedor del modo activo (D-019); lo decide todo
 * `FocusSync`.
 */
class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as IsitekiApp).container
        val habitId = intent.getStringExtra(FocusIntents.EXTRA_HABIT) ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                handle(container, intent, habitId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Enfoque no atendido: ${intent.action}", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(c: AppContainer, intent: Intent, habitId: String) {
        val sync = c.focusSync
        when (intent.action) {
            FocusIntents.ACTION_END -> {
                val endsAt = intent.getLongExtra(FocusIntents.EXTRA_ENDS_AT, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE } ?: return
                sync.onAlarm(habitId, endsAt, intent.getStringExtra(FocusIntents.EXTRA_MODE) ?: return)
            }
            FocusIntents.ACTION_TOGGLE -> sync.togglePause(habitId)
            FocusIntents.ACTION_EXTEND -> sync.extend(habitId)
            FocusIntents.ACTION_DONE -> {
                sync.done(habitId)
                c.rescheduleReminders()
            }
        }
    }

    private companion object {
        const val TAG = "IsitekiFocus"
    }
}
