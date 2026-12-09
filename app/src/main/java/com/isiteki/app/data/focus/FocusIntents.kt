package com.isiteki.app.data.focus

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

/**
 * Acciones y extras del enfoque (D-032): la alarma de fin, los botones de las notificaciones y la
 * pantalla que abren. Solo llevan el hábito, el fin programado y el modo: lo demás se relee.
 */
object FocusIntents {
    const val ACTION_END = "com.isiteki.app.focus.END"
    const val ACTION_TOGGLE = "com.isiteki.app.focus.TOGGLE"
    const val ACTION_DONE = "com.isiteki.app.focus.DONE"
    const val ACTION_EXTEND = "com.isiteki.app.focus.EXTEND"

    const val EXTRA_HABIT = "focus_habit"
    const val EXTRA_ENDS_AT = "focus_ends_at"
    const val EXTRA_MODE = "focus_mode"

    /** Qué pide abrir una notificación en `MainActivity`: [OPEN], [FINISH] o [START]. */
    const val EXTRA_OPEN = "focus_open"

    /** Día del hábito que se empieza con `EMPEZAR` (aviso de hábito), en ISO. */
    const val EXTRA_DATE = "focus_date"

    /** Id del aviso de hábito que se cierra al empezar desde él. */
    const val EXTRA_REMINDER = "focus_reminder"

    /** La pantalla de enfoque. */
    const val OPEN = "open"

    /** La pantalla de enfoque con la hoja `Llevas N min. ¿Lo marcas como hecho?` (`TERMINAR`). */
    const val FINISH = "finish"

    /** Empieza un enfoque del hábito y abre la pantalla (`EMPEZAR` del aviso de hábito). */
    const val START = "start"

    /** Ids de las notificaciones: la fijada y el aviso de fin (otro id, para que el fin suene). */
    const val ONGOING_ID = 0x0F0C05
    const val END_ID = 0x0F0C0E

    /** Intent explícito hacia [receiver] con [action]; la URI lo hace único por acción. */
    fun broadcast(context: Context, receiver: Class<*>, action: String, habitId: String): Intent =
        Intent(context, receiver).setAction(action).setData("isiteki://focus/$action".toUri()).putExtra(EXTRA_HABIT, habitId)

    /** Botón que emite [action] hacia [receiver] para [habitId]. */
    fun actionIntent(context: Context, receiver: Class<*>, action: String, habitId: String): PendingIntent =
        PendingIntent.getBroadcast(context, action.hashCode(), broadcast(context, receiver, action, habitId), FLAGS)

    /**
     * Abre la app con [open] ([OPEN], [FINISH] o [START]). [key] distingue el `PendingIntent` (Android
     * compara acción, datos y componente, no los extras); [extras] añade lo que haga falta.
     */
    fun openApp(context: Context, open: String, key: String, extras: Intent.() -> Unit = {}): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setData("isiteki://focus/open/$open/${Uri.encode(key)}".toUri())
            .putExtra(EXTRA_OPEN, open)
            .extras()
        return PendingIntent.getActivity(context, "$open|$key".hashCode(), launch, FLAGS)
    }

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
}
