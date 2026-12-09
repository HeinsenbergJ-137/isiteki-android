package com.isiteki.app.data.focus

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.isiteki.app.R
import com.isiteki.app.domain.repository.FocusNotificationPoster
import com.isiteki.app.domain.rules.FOCUS_END_TEXT
import com.isiteki.app.domain.rules.FocusNotificationView
import com.isiteki.app.domain.rules.FocusRef

/**
 * Notificaciones del enfoque (D-032). Canal `enfoque` (importancia baja: no suena en cada cambio)
 * para la notificación fijada, sin servicio en primer plano: la cuenta atrás es el cronómetro del
 * sistema. En Android 16+ pide la actualización en vivo (chip en la barra de estado) si el usuario lo
 * permite. Canal `enfoque_fin` (importancia alta, sonido `fin_enfoque`) para el aviso de fin: el
 * sonido de un canal no cambia después de crearlo, así que no puede ser el canal `habitos`.
 *
 * @param receiver el receptor de los botones (`PAUSAR`/`SEGUIR`, `HECHO`, `+5 MIN`).
 * @param mode modo de datos que publica (D-019): viaja en cada botón con la versión de la sesión.
 */
class SystemFocusPoster(context: Context, private val receiver: Class<*>, private val mode: String) : FocusNotificationPoster {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    /** Crea los dos canales (no hace nada si ya existen). */
    fun ensureChannels() {
        val sound = "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${appContext.packageName}/${R.raw.fin_enfoque}".toUri()
        val audio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val ongoing = NotificationChannel(CHANNEL_FOCUS, appContext.getString(R.string.channel_focus), NotificationManager.IMPORTANCE_LOW)
            .apply { description = appContext.getString(R.string.channel_focus_description) }
        val end = NotificationChannel(CHANNEL_END, appContext.getString(R.string.channel_focus_end), NotificationManager.IMPORTANCE_HIGH)
            .apply {
                description = appContext.getString(R.string.channel_focus_end_description)
                setSound(sound, audio)
            }
        manager.createNotificationChannels(listOf(ongoing, end))
    }

    override fun showOngoing(ref: FocusRef, view: FocusNotificationView) {
        ensureChannels()
        val toggle = if (view.paused) R.string.focus_action_resume else R.string.focus_action_pause
        val command = if (view.paused) FocusIntents.ACTION_RESUME else FocusIntents.ACTION_PAUSE
        val builder = NotificationCompat.Builder(appContext, CHANNEL_FOCUS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(Color.BLACK)
            .setContentTitle(view.title)
            .setContentText(view.text)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(!view.paused)
            .setContentIntent(FocusIntents.openApp(appContext, FocusIntents.OPEN, ref.sessionId))
            .addAction(0, appContext.getString(toggle), action(command, ref))
            .addAction(
                0,
                appContext.getString(R.string.focus_action_finish),
                FocusIntents.openApp(appContext, FocusIntents.FINISH, ref.sessionId),
            )
        if (!view.paused) {
            builder.setWhen(view.realEndsAtMillis).setUsesChronometer(true).setChronometerCountDown(true)
        }
        if (view.promote && canPromote()) promote(builder, view, ref)
        post(FocusIntents.ONGOING_ID, builder.build())
    }

    override fun cancelOngoing() = manager.cancel(FocusIntents.ONGOING_ID)

    override fun showEnd(ref: FocusRef, title: String, sound: Boolean) {
        ensureChannels()
        val notification = NotificationCompat.Builder(appContext, CHANNEL_END)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(Color.BLACK)
            .setContentTitle(title)
            .setContentText(FOCUS_END_TEXT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(true)
            .setSilent(!sound)
            .setAutoCancel(true)
            .setContentIntent(FocusIntents.openApp(appContext, FocusIntents.OPEN, ref.sessionId))
            .addAction(0, appContext.getString(R.string.reminder_action_done), action(FocusIntents.ACTION_DONE, ref))
            .addAction(0, appContext.getString(R.string.focus_action_extend), action(FocusIntents.ACTION_EXTEND, ref))
            .build()
        post(FocusIntents.END_ID, notification)
    }

    override fun showEndResult(title: String, text: String) {
        ensureChannels()
        val notification = NotificationCompat.Builder(appContext, CHANNEL_END)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(Color.BLACK)
            .setContentTitle(title)
            .setContentText(text)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(RESULT_TIMEOUT_MS)
            .build()
        post(FocusIntents.END_ID, notification)
    }

    override fun cancelEnd() = manager.cancel(FocusIntents.END_ID)

    /** Android 16+ y el usuario permite actualizaciones en vivo a la app. */
    private fun canPromote(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && manager.canPostPromotedNotifications()

    /**
     * Actualización en vivo (guía oficial «Live Updates»): fija, con título, sin `setColorized`, sin
     * vistas propias y en un canal que no es `IMPORTANCE_MIN`. `ProgressStyle` con lo ya corrido; el
     * chip muestra el cronómetro mientras corre y `24 min` en pausa. Si el usuario la quita, el
     * `deleteIntent` lo anota para la sesión y no se vuelve a pedir la promoción.
     */
    private fun promote(builder: NotificationCompat.Builder, view: FocusNotificationView, ref: FocusRef) {
        val style = NotificationCompat.ProgressStyle()
            .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(view.progressMax)))
            .setProgress(view.progress)
        builder.setStyle(style).setRequestPromotedOngoing(true).setDeleteIntent(action(FocusIntents.ACTION_DISMISSED, ref))
        view.shortText?.let(builder::setShortCriticalText)
    }

    private fun action(action: String, ref: FocusRef) = FocusIntents.actionIntent(appContext, receiver, action, mode, ref)

    private fun post(id: Int, notification: Notification) {
        // En Android 12 o anterior, ContextCompat responde según «notificaciones activadas».
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        manager.notify(id, notification)
    }

    private companion object {
        const val CHANNEL_FOCUS = "enfoque"
        const val CHANNEL_END = "enfoque_fin"
        const val RESULT_TIMEOUT_MS = 4_000L
    }
}
