package com.isiteki.app.data.reminders

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import com.isiteki.app.R
import com.isiteki.app.data.focus.FocusIntents
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.ReminderKind
import com.isiteki.app.domain.rules.ReminderTarget
import com.isiteki.app.domain.rules.SNOOZE_TOO_LATE_TEXT
import com.isiteki.app.domain.rules.canSnooze
import kotlinx.datetime.LocalDate

/**
 * Notificaciones de los avisos (D-029). Canal `habitos` (importancia alta, sonido `aviso_habito`)
 * para la hora de cada hábito y de cada tarea (D-041) y canal `rutina` (importancia por defecto) para la mañana y la noche.
 * Sin permiso de notificaciones no muestra nada (las alarmas siguen programadas).
 *
 * @param receiver el receptor de los botones `HECHO` y `+10 MIN`.
 */
class ReminderNotifier(context: Context, private val receiver: Class<*>) {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    /** Crea los dos canales (no hace nada si ya existen: el sonido de un canal no cambia después). */
    fun ensureChannels() {
        val sound = "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${appContext.packageName}/${R.raw.aviso_habito}".toUri()
        val audio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val habits = NotificationChannel(CHANNEL_HABITS, appContext.getString(R.string.channel_habits), NotificationManager.IMPORTANCE_HIGH)
            .apply {
                description = appContext.getString(R.string.channel_habits_description)
                setSound(sound, audio)
            }
        val routine = NotificationChannel(
            CHANNEL_ROUTINE,
            appContext.getString(R.string.channel_routine),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = appContext.getString(R.string.channel_routine_description) }
        manager.createNotificationChannels(listOf(habits, routine))
    }

    /**
     * Muestra [reminder]: título y texto de `ReminderRules`; los de hábito, con `EMPEZAR` (enfoque,
     * D-032), `HECHO` y `+10 MIN`
     * (este, solo si aún cabe otra hora hoy: `canSnooze`). Con [snoozeRefused], la misma notificación
     * dice `Ya no se puede aplazar hoy.`, sin sonido y solo con `HECHO`.
     */
    fun show(reminder: Reminder, snoozeRefused: Boolean = false) {
        ensureChannels()
        val habit = reminder.kind == ReminderKind.HABIT
        // Una tarea avisa como un hábito (canal alto, `HECHO` y `+10 MIN`), sin `EMPEZAR`: no tiene minutos.
        val timed = habit || reminder.kind == ReminderKind.TASK
        val builder = NotificationCompat.Builder(appContext, if (timed) CHANNEL_HABITS else CHANNEL_ROUTINE)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(NOTIFICATION_COLOR)
            .setContentTitle(reminder.title)
            .setContentText(if (snoozeRefused) SNOOZE_TOO_LATE_TEXT else reminder.text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(if (timed) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setSilent(snoozeRefused)
            .setAutoCancel(true)
            .setContentIntent(openApp(reminder.id, reminder.target, reminder.date))
        if (timed) {
            if (habit) startFocus(reminder)?.let { builder.addAction(0, appContext.getString(R.string.reminder_action_start), it) }
            builder.addAction(0, appContext.getString(R.string.reminder_action_done), action(ReminderIntents.ACTION_DONE, reminder))
            if (!snoozeRefused && canSnooze(reminder.time)) {
                builder.addAction(0, appContext.getString(R.string.reminder_action_snooze), action(ReminderIntents.ACTION_SNOOZE, reminder))
            }
        }
        if (reminder.kind == ReminderKind.TASK) builder.addExtras(bundleOf(EXTRA_TASK_TIME to reminder.time.toString()))
        post(reminder.id, builder.build())
    }

    /**
     * Tras `HECHO`: la misma notificación pasa a [text] (`Hecho. +45 min` o `Ya registrado.`,
     * `habitDoneConfirmation`), sin sonido, y se cierra a los 4 s.
     */
    fun showDone(id: String, title: String, text: String, date: LocalDate, target: ReminderTarget = ReminderTarget.TODAY) {
        val notification = NotificationCompat.Builder(appContext, CHANNEL_HABITS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(NOTIFICATION_COLOR)
            .setContentTitle(title)
            .setContentText(text)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(DONE_TIMEOUT_MS)
            .setContentIntent(openApp(id, target, date))
            .build()
        post(id, notification)
    }

    fun cancel(id: String) = manager.cancel(id, ReminderIntents.requestCode(id))

    /**
     * Retira de la bandeja los avisos de tarea que ya no valen (D-041): la tarea se completó, se borró,
     * volvió al inbox o cambió de hora dentro de la app. [live] son los vigentes, por id, con su hora
     * (`liveTaskReminders`). La confirmación de `HECHO` no lleva hora: se va sola.
     */
    fun retireTaskNotices(live: Map<String, String>) {
        manager.activeNotifications.forEach { shown ->
            val id = shown.tag ?: return@forEach
            val time = shown.notification.extras.getString(EXTRA_TASK_TIME) ?: return@forEach
            if (live[id] != time) manager.cancel(id, shown.id)
        }
    }

    private fun post(id: String, notification: Notification) {
        // En Android 12 o anterior, ContextCompat responde según «notificaciones activadas».
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        // El id textual va de etiqueta: dos avisos con el mismo código (colisión del hash) no se pisan.
        manager.notify(id, ReminderIntents.requestCode(id), notification)
    }

    /** Abre la app en la pantalla del aviso (`MainActivity` lee [ReminderIntents.EXTRA_OPEN]). */
    private fun openApp(id: String, target: ReminderTarget, date: LocalDate): PendingIntent? {
        val launch = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName) ?: return null
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ReminderIntents.EXTRA_OPEN, target.name)
            .putExtra(ReminderIntents.EXTRA_OPEN_DATE, date.toString())
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(appContext, ReminderIntents.requestCode(id), launch, flags)
    }

    /**
     * `EMPEZAR`: abre la app, que empieza un enfoque del hábito (las mismas comprobaciones que «Solo
     * hoy») y muestra la pantalla de enfoque; si ya hay otra sesión, abre esa. Es una actividad y no
     * un receptor: Android no deja abrir pantallas desde el receptor de un botón.
     */
    private fun startFocus(reminder: Reminder): PendingIntent? {
        val habitId = reminder.habitId ?: return null
        return FocusIntents.openApp(appContext, FocusIntents.START, reminder.id) {
            putExtra(FocusIntents.EXTRA_HABIT, habitId)
            putExtra(FocusIntents.EXTRA_DATE, reminder.date.toString())
            putExtra(FocusIntents.EXTRA_REMINDER, reminder.id)
        }
    }

    private fun action(action: String, reminder: Reminder): PendingIntent {
        val intent = ReminderIntents.broadcast(appContext, receiver, action, reminder.id)
            .putExtra(ReminderIntents.EXTRA_ID, reminder.id)
            .putExtra(ReminderIntents.EXTRA_DATE, reminder.date.toString())
            .putExtra(ReminderIntents.EXTRA_HABIT, reminder.habitId)
            .putExtra(ReminderIntents.EXTRA_TASK, reminder.taskId)
            .putExtra(ReminderIntents.EXTRA_TIME, reminder.time.toString())
            .putExtra(ReminderIntents.EXTRA_TITLE, reminder.title)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(appContext, ReminderIntents.requestCode(reminder.id), intent, flags)
    }

    private companion object {
        const val CHANNEL_HABITS = "habitos"
        const val CHANNEL_ROUTINE = "rutina"
        const val DONE_TIMEOUT_MS = 4_000L

        /** Extra de la notificación de una tarea con la hora que anuncia ([retireTaskNotices]). */
        const val EXTRA_TASK_TIME = "isiteki_task_time"

        /** Acento de la notificación en negro: sin él, algunas capas (HONOR) pintan el icono sobre su azul. */
        const val NOTIFICATION_COLOR = Color.BLACK
    }
}
