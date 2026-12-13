package com.isiteki.app.data.reminders

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.core.content.edit
import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.rules.BootAlarm
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.ringsAsAlarm
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * Alarmas de los avisos con AlarmManager (D-029). Con «Avisos puntuales» concedido (Android 12+),
 * `setExactAndAllowWhileIdle`; si no, `setWindow` de 10 minutos. Los ids programados se guardan en un
 * archivo común a los dos modos de datos (D-019) para poder cancelarlos al cambiar de modo.
 *
 * @param receiver el receptor que muestra el aviso al sonar (vive en la raíz de la app).
 * @param mode modo de datos que programa (D-019): viaja en la alarma con el instante del aviso para
 * que, al sonar, se descarte una alarma antigua o de otros datos (`RescheduleReminders.findDelivery`).
 */
class AlarmReminderScheduler(context: Context, private val receiver: Class<*>, private val mode: String) : ReminderScheduler {
    private val appContext = context.applicationContext
    private val alarms: AlarmManager = requireNotNull(appContext.getSystemService(AlarmManager::class.java))
    private val prefs = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Copias de las alarmas fuertes para volver a armarlas antes del primer desbloqueo (O-008). */
    private val bootAlarms = BootAlarmStore(appContext)

    override fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    override suspend fun scheduledIds(): Set<String> = prefs.getStringSet(KEY_IDS, null).orEmpty().toSet()

    override suspend fun saveScheduledIds(ids: Set<String>) {
        prefs.edit { putStringSet(KEY_IDS, ids) }
        bootAlarms.retain(ids)
    }

    override fun schedule(reminder: Reminder, at: Instant) {
        val intent = ReminderIntents.broadcast(appContext, receiver, ReminderIntents.ACTION_FIRE, reminder.id)
            .putExtra(ReminderIntents.EXTRA_ID, reminder.id)
            .putExtra(ReminderIntents.EXTRA_DATE, reminder.date.toString())
            .putExtra(ReminderIntents.EXTRA_AT, reminder.at.toEpochMilliseconds())
            .putExtra(ReminderIntents.EXTRA_MODE, mode)
        val pending = PendingIntent.getBroadcast(
            appContext,
            ReminderIntents.requestCode(reminder.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (ringsAsAlarm(reminder)) {
            bootAlarms.put(BootAlarm(reminder.id, reminder.date, reminder.at, at, mode, reminder.title, reminder.text.orEmpty()))
        } else {
            bootAlarms.remove(reminder.id)
        }
        if (reminder.alarm && setAlarmClock(at.toEpochMilliseconds(), pending)) return
        setAlarm(at.toEpochMilliseconds(), pending)
    }

    /**
     * Una alarma (D-042) va con `setAlarmClock`: el sistema la trata como un despertador (icono de
     * alarma, nunca la retrasa el ahorro de batería). Necesita «Avisos puntuales»; sin ellos, `false`.
     */
    private fun setAlarmClock(millis: Long, pending: PendingIntent): Boolean {
        if (!canScheduleExact()) return false
        val launch = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName) ?: return false
        val show = PendingIntent.getActivity(
            appContext,
            SHOW_CODE,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return try {
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(millis, show), pending)
            true
        } catch (e: SecurityException) {
            android.util.Log.w(TAG, "Sin alarmas exactas", e)
            false
        }
    }

    override fun scheduleQuiet(id: String, after: Duration) {
        val intent = ReminderIntents.broadcast(appContext, receiver, ReminderIntents.ACTION_QUIET, id)
            .putExtra(ReminderIntents.EXTRA_ID, id)
        val pending = PendingIntent.getBroadcast(
            appContext,
            ReminderIntents.requestCode(id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val trigger = SystemClock.elapsedRealtime() + after.inWholeMilliseconds
        // Puntual si se puede: con el móvil en reposo, la inexacta puede llegar tarde (y la alarma sonaría de más).
        if (canScheduleExact()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
                return
            } catch (e: SecurityException) {
                android.util.Log.w(TAG, "Sin alarmas exactas", e)
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
    }

    override fun canUseFullScreen(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        return appContext.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true
    }

    override fun cancel(id: String) {
        bootAlarms.remove(id)
        val intent = ReminderIntents.broadcast(appContext, receiver, ReminderIntents.ACTION_FIRE, id)
        val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        PendingIntent.getBroadcast(appContext, ReminderIntents.requestCode(id), intent, flags)?.let {
            alarms.cancel(it)
            it.cancel()
        }
    }

    override fun scheduleRefresh(at: Instant) {
        val intent = ReminderIntents.broadcast(appContext, receiver, ReminderIntents.ACTION_REFRESH, REFRESH_ID)
        val pending = PendingIntent.getBroadcast(
            appContext,
            ReminderIntents.requestCode(REFRESH_ID),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Inexacta a propósito: solo hace avanzar la ventana de 36 h.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilliseconds(), pending)
    }

    private fun setAlarm(millis: Long, pending: PendingIntent) {
        if (canScheduleExact()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
                return
            } catch (e: SecurityException) {
                // El permiso se retiró entre la comprobación y la llamada: se programa en ventana.
                android.util.Log.w(TAG, "Sin alarmas exactas", e)
            }
        }
        alarms.setWindow(AlarmManager.RTC_WAKEUP, millis, WINDOW_MS, pending)
    }

    private companion object {
        const val TAG = "IsitekiReminders"
        const val FILE = "isiteki_reminders"
        const val KEY_IDS = "scheduled_ids"
        const val REFRESH_ID = "refresh"
        const val WINDOW_MS = 10 * 60 * 1000L
        const val SHOW_CODE = 0x15e7
    }
}
