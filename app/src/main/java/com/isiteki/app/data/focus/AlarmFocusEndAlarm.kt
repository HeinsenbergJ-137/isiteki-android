package com.isiteki.app.data.focus

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.util.Log
import com.isiteki.app.domain.repository.FocusEndAlarm

/**
 * Alarma del fin del enfoque con AlarmManager (D-032, la infraestructura de D-029): exacta con
 * «Avisos puntuales»; si no, inexacta con `setAndAllowWhileIdle` (Android puede diferirla, pero también
 * suena en Doze, a diferencia de una ventana). Solo hay una (mismo `PendingIntent`): programar otra
 * sustituye a la anterior.
 *
 * @param receiver el receptor que muestra el aviso de fin.
 * @param mode modo de datos que la programa (D-019): viaja en la alarma.
 */
class AlarmFocusEndAlarm(context: Context, private val receiver: Class<*>, private val mode: String) : FocusEndAlarm {
    private val appContext = context.applicationContext
    private val alarms: AlarmManager = requireNotNull(appContext.getSystemService(AlarmManager::class.java))

    override fun schedule(realAtMillis: Long, habitId: String, endsAtMillis: Long) {
        val intent = FocusIntents.broadcast(appContext, receiver, FocusIntents.ACTION_END, habitId)
            .putExtra(FocusIntents.EXTRA_ENDS_AT, endsAtMillis)
            .putExtra(FocusIntents.EXTRA_MODE, mode)
        val pending = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, realAtMillis, pending)
                return
            } catch (e: SecurityException) {
                // El permiso se retiró entre la comprobación y la llamada: se programa inexacta.
                Log.w(TAG, "Sin alarmas exactas", e)
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, realAtMillis, pending)
    }

    override fun cancel() {
        val intent = FocusIntents.broadcast(appContext, receiver, FocusIntents.ACTION_END, "")
        val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        PendingIntent.getBroadcast(appContext, REQUEST_CODE, intent, flags)?.let {
            alarms.cancel(it)
            it.cancel()
        }
    }

    private companion object {
        const val TAG = "IsitekiFocus"
        const val REQUEST_CODE = 0x0F0CA1
    }
}
