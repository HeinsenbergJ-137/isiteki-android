package com.isiteki.app.data.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.rules.Reminder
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

    override fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    override suspend fun scheduledIds(): Set<String> = prefs.getStringSet(KEY_IDS, null).orEmpty().toSet()

    override suspend fun saveScheduledIds(ids: Set<String>) {
        prefs.edit { putStringSet(KEY_IDS, ids) }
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
        setAlarm(at.toEpochMilliseconds(), pending)
    }

    override fun cancel(id: String) {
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
    }
}
