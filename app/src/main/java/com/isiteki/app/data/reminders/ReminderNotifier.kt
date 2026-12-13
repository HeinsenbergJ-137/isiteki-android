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
import android.media.RingtoneManager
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
import com.isiteki.app.domain.rules.alarmTimeoutMinutes
import com.isiteki.app.domain.rules.canSnooze
import com.isiteki.app.domain.rules.ringsAsAlarm
import kotlinx.datetime.LocalDate

/**
 * Notificaciones de los avisos (D-029). Canal `habitos` (importancia alta, sonido `aviso_habito`)
 * para la hora de cada hábito y de cada tarea (D-041) y canal `rutina` (importancia por defecto) para la mañana y la noche.
 * Sin permiso de notificaciones no muestra nada (las alarmas siguen programadas).
 *
 * Un hábito o una tarea con `ALARMA` (D-042) van por el canal `alarmas`: sonido de alarma del sistema
 * en bucle (`FLAG_INSISTENT`, uso «alarma»: suena también en silencio), vibración y pantalla completa.
 *
 * @param receiver el receptor de los botones `HECHO` y `+10 MIN`.
 * @param alarmScreen la pantalla completa de una alarma.
 * @param mode modo de datos (D-019) que viaja en los botones: uno de otros datos no escribe.
 */
class ReminderNotifier(
    context: Context,
    private val receiver: Class<*>,
    private val alarmScreen: Class<*>? = null,
    private val mode: String? = null,
    private val canScheduleExact: () -> Boolean = { true },
) {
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
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: sound
        val alarmAudio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val alarms = NotificationChannel(CHANNEL_ALARMS, appContext.getString(R.string.channel_alarms), NotificationManager.IMPORTANCE_HIGH)
            .apply {
                description = appContext.getString(R.string.channel_alarms_description)
                setSound(alarmSound, alarmAudio)
                enableVibration(true)
                vibrationPattern = ALARM_VIBRATION
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        manager.createNotificationChannels(listOf(habits, routine, alarms))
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
        val alarm = ringsAsAlarm(reminder, snoozeRefused)
        val channel = when {
            alarm -> CHANNEL_ALARMS
            timed -> CHANNEL_HABITS
            else -> CHANNEL_ROUTINE
        }
        val builder = NotificationCompat.Builder(appContext, channel)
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
        // La hora que anuncia: si deja de ser la vigente, el aviso se retira ([retireStale]).
        if (timed) builder.addExtras(bundleOf(EXTRA_NOTICE_TIME to reminder.time.toString()))
        if (alarm) {
            builder.setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .addExtras(bundleOf(EXTRA_ALARM to true))
            alarmScreenIntent(reminder)?.let { builder.setFullScreenIntent(it, true) }
            // Tope de seguridad; sin «Avisos puntuales», el silenciado puede llegar tarde y caduca a los 3 min.
            builder.setTimeoutAfter(alarmTimeoutMinutes(canScheduleExact()) * 60_000L)
        }
        val notification = builder.build()
        // En bucle hasta que se toque, se quite o se calle a los `ALARM_RING_MINUTES` ([quiet]).
        if (alarm) notification.flags = notification.flags or Notification.FLAG_INSISTENT
        post(reminder.id, notification)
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
     * Calla la alarma [id] si sigue sonando (D-042): la misma notificación, sin bucle ni pantalla
     * completa y sin volver a sonar. Sigue en la bandeja con sus botones.
     */
    fun quiet(id: String) {
        val shown =
            manager.activeNotifications.firstOrNull { it.tag == id && it.notification.flags and Notification.FLAG_INSISTENT != 0 } ?: return
        // Sin caducidad: callada, queda en la bandeja con sus botones hasta que se atienda.
        val notification = Notification.Builder.recoverBuilder(appContext, shown.notification)
            .setTimeoutAfter(0)
            .setOnlyAlertOnce(true)
            .setFullScreenIntent(null, false)
            .build()
        notification.flags = notification.flags and Notification.FLAG_INSISTENT.inv()
        post(id, notification)
    }

    /**
     * Si la alarma [id] sigue pendiente en la bandeja (sonando o callada): la pantalla de alarma se
     * cierra cuando ya no lo está. La confirmación de `HECHO`, con el mismo id, no cuenta.
     */
    fun isAlarmShown(id: String): Boolean =
        manager.activeNotifications.any { it.tag == id && it.notification.extras.getBoolean(EXTRA_ALARM) }

    /** Ids de los avisos de hábito y de tarea que hay ahora en la bandeja (las confirmaciones no cuentan). */
    fun shownTimedIds(): Set<String> =
        manager.activeNotifications.filter { it.notification.extras.getString(EXTRA_NOTICE_TIME) != null }.mapNotNull { it.tag }.toSet()

    /**
     * Retira de la bandeja los avisos de hábito y de tarea que ya no valen (D-041, D-042), alarmas
     * sonando incluidas: [live] son los vigentes, por id, con su hora (`liveShownReminders`). La
     * confirmación de `HECHO` no lleva hora: se va sola.
     */
    fun retireStale(live: Map<String, String>) {
        manager.activeNotifications.forEach { shown ->
            val id = shown.tag ?: return@forEach
            val time = shown.notification.extras.getString(EXTRA_NOTICE_TIME) ?: return@forEach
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
            // La URI hace único el PendingIntent por aviso aunque dos ids compartan código (O-007).
            .setData("isiteki://reminder/open/${android.net.Uri.encode(id)}".toUri())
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

    /** Pantalla completa de la alarma (D-042), con lo que necesita para sus botones. */
    private fun alarmScreenIntent(reminder: Reminder): PendingIntent? {
        val screen = alarmScreen ?: return null
        val intent = Intent(appContext, screen)
            .setData("isiteki://alarm/${android.net.Uri.encode(reminder.id)}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            .putExtra(ReminderIntents.EXTRA_ID, reminder.id)
            .putExtra(ReminderIntents.EXTRA_DATE, reminder.date.toString())
            .putExtra(ReminderIntents.EXTRA_HABIT, reminder.habitId)
            .putExtra(ReminderIntents.EXTRA_TASK, reminder.taskId)
            .putExtra(ReminderIntents.EXTRA_TIME, reminder.time.toString())
            .putExtra(ReminderIntents.EXTRA_TITLE, reminder.title)
            .putExtra(ReminderIntents.EXTRA_TEXT, reminder.text)
            .putExtra(ReminderIntents.EXTRA_CAN_SNOOZE, canSnooze(reminder.time))
            .putExtra(ReminderIntents.EXTRA_MODE, mode)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(appContext, ReminderIntents.requestCode(reminder.id), intent, flags)
    }

    private fun action(action: String, reminder: Reminder): PendingIntent {
        val intent = ReminderIntents.broadcast(appContext, receiver, action, reminder.id)
            .putExtra(ReminderIntents.EXTRA_ID, reminder.id)
            .putExtra(ReminderIntents.EXTRA_DATE, reminder.date.toString())
            .putExtra(ReminderIntents.EXTRA_HABIT, reminder.habitId)
            .putExtra(ReminderIntents.EXTRA_TASK, reminder.taskId)
            .putExtra(ReminderIntents.EXTRA_TIME, reminder.time.toString())
            .putExtra(ReminderIntents.EXTRA_TITLE, reminder.title)
            .putExtra(ReminderIntents.EXTRA_MODE, mode)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(appContext, ReminderIntents.requestCode(reminder.id), intent, flags)
    }

    companion object {
        private const val CHANNEL_HABITS = "habitos"
        private const val CHANNEL_ROUTINE = "rutina"
        internal const val CHANNEL_ALARMS = "alarmas"

        /** Marca de una notificación que es una alarma (D-042). */
        private const val EXTRA_ALARM = "isiteki_alarm"

        /** Vibración de la alarma: larga y repetida por el bucle del sonido. */
        private val ALARM_VIBRATION = longArrayOf(0, 800, 400, 800, 400, 800)
        private const val DONE_TIMEOUT_MS = 4_000L

        /** Extra de la notificación de un hábito o una tarea con la hora que anuncia ([retireStale]). */
        private const val EXTRA_NOTICE_TIME = "isiteki_task_time"

        /** Acento de la notificación en negro: sin él, algunas capas (HONOR) pintan el icono sobre su azul. */
        private const val NOTIFICATION_COLOR = Color.BLACK
    }
}
