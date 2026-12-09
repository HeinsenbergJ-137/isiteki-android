package com.isiteki.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.isiteki.app.IsitekiApp
import com.isiteki.app.data.focus.FocusIntents
import com.isiteki.app.domain.repository.FocusAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Receptor del enfoque (D-032): la alarma de fin, los botones `PAUSAR`, `SEGUIR`, `HECHO` y
 * `+5 MIN` de sus notificaciones y el descarte de la actualización en vivo. No es exportado. Usa el
 * contenedor del modo activo (D-019); lo decide todo `FocusSync`, que descarta sin efectos lo que
 * llegue caducado o de otros datos.
 */
class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as IsitekiApp).container
        val action = FocusIntents.actionOf(intent) ?: return
        val ref = FocusIntents.refOf(intent) ?: return
        val mode = intent.getStringExtra(FocusIntents.EXTRA_MODE) ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                val applied = container.focusSync.handle(action, ref, mode)
                if (applied && action == FocusAction.DONE) container.rescheduleReminders()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Enfoque no atendido: ${intent.action}", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "IsitekiFocus"
    }
}
