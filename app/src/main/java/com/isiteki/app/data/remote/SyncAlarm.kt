package com.isiteki.app.data.remote

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.net.toUri

/**
 * Sincronización de fondo (D-044): una alarma inexacta cada hora que baja lo que un asistente o el
 * otro móvil escribieron, para que sus avisos suenen aunque no se abra la app. Sin sesión, se cancela.
 */
class SyncAlarm(context: Context, private val receiver: Class<*>) {
    private val appContext = context.applicationContext
    private val alarms = appContext.getSystemService(AlarmManager::class.java)

    fun schedule() {
        val first = SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES
        alarms?.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, first, AlarmManager.INTERVAL_HOUR, pending())
    }

    fun cancel() {
        alarms?.cancel(pending())
    }

    private fun pending(): PendingIntent {
        val intent = Intent(appContext, receiver).setAction(ACTION).setData("isiteki://sync".toUri())
        return PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION = "com.isiteki.app.SYNC"
        private const val REQUEST_CODE = 0x5e11
    }
}
