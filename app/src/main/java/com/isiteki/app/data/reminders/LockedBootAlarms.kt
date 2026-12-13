package com.isiteki.app.data.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.isiteki.app.R
import com.isiteki.app.domain.rules.BootAlarm
import com.isiteki.app.domain.rules.LOCKED_ALARM_TIMEOUT

/**
 * Alarmas fuertes antes del primer desbloqueo (O-008). Solo usa el almacenamiento protegido del
 * dispositivo ([BootAlarmStore]), AlarmManager y las notificaciones: nunca la base ni los ajustes, que
 * no se pueden abrir hasta desbloquear.
 *
 * @param receiver el receptor `directBootAware` que recibe estas alarmas al sonar.
 */
class LockedBootAlarms(context: Context, private val receiver: Class<*>) {
    private val appContext = context.applicationContext
    private val alarms: AlarmManager = requireNotNull(appContext.getSystemService(AlarmManager::class.java))
    val store = BootAlarmStore(appContext)

    /** Arma [list] (ya filtradas con `bootAlarmsToArm`) con su instante real. */
    fun arm(list: List<BootAlarm>) = list.forEach { alarm ->
        val pending = pendingFor(alarm.id)
        val millis = alarm.trigger.toEpochMilliseconds()
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        try {
            if (exact) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
            } else {
                alarms.setWindow(AlarmManager.RTC_WAKEUP, millis, WINDOW_MS, pending)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Sin alarmas exactas", e)
            alarms.setWindow(AlarmManager.RTC_WAKEUP, millis, WINDOW_MS, pending)
        }
    }

    /** Cancela las armadas al arrancar: tras desbloquear, las alarmas normales las sustituyen. */
    fun cancelAll() = store.all().forEach { alarm ->
        PendingIntent.getBroadcast(
            appContext,
            code(alarm.id),
            intent(alarm.id),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
            ?.let {
                alarms.cancel(it)
                it.cancel()
            }
    }

    /** Quita las armadas al arrancar y todas las copias («Reiniciar mis datos»). */
    fun clearAll() {
        cancelAll()
        store.clear()
    }

    /**
     * Muestra [alarm] con el móvil bloqueado: canal de alarmas, en bucle y como mucho
     * [LOCKED_ALARM_TIMEOUT]. Sin botones ni pantalla completa: marcar o aplazar escribe en la base,
     * que no se puede abrir hasta desbloquear.
     */
    fun showLocked(alarm: BootAlarm) {
        ReminderNotifier(appContext, receiver).ensureChannels()
        val notification = NotificationCompat.Builder(appContext, ReminderNotifier.CHANNEL_ALARMS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(android.graphics.Color.BLACK)
            .setContentTitle(alarm.title)
            .setContentText(alarm.text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setTimeoutAfter(LOCKED_ALARM_TIMEOUT.inWholeMilliseconds)
            .build()
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        val manager = NotificationManagerCompat.from(appContext)
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(alarm.id, ReminderIntents.requestCode(alarm.id), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Sin permiso de notificaciones", e)
        }
    }

    private fun pendingFor(id: String): PendingIntent = PendingIntent.getBroadcast(
        appContext,
        code(id),
        intent(id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Solo lleva el id: lo que se muestra sale del almacén, no de un intent que otra app podría falsificar. */
    private fun intent(id: String): Intent =
        ReminderIntents.broadcast(appContext, receiver, ACTION_LOCKED_FIRE, id).putExtra(ReminderIntents.EXTRA_ID, id)

    private fun code(id: String): Int = "boot|$id".hashCode()

    companion object {
        const val ACTION_LOCKED_FIRE = "com.isiteki.app.reminder.LOCKED_FIRE"
        private const val TAG = "IsitekiReminders"
        private const val WINDOW_MS = 10 * 60 * 1000L
    }
}
