package com.isiteki.app.data.focus

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import com.isiteki.app.domain.repository.FocusAction
import com.isiteki.app.domain.rules.FocusRef

/**
 * Acciones y extras del enfoque (D-032): la alarma de fin, los botones de las notificaciones y la
 * pantalla que abren. Llevan el modo de datos y la versión de la sesión (id y revisión): lo demás se
 * relee, y `FocusSync` descarta lo caducado.
 */
object FocusIntents {
    const val ACTION_END = "com.isiteki.app.focus.END"
    const val ACTION_PAUSE = "com.isiteki.app.focus.PAUSE"
    const val ACTION_RESUME = "com.isiteki.app.focus.RESUME"
    const val ACTION_DONE = "com.isiteki.app.focus.DONE"
    const val ACTION_EXTEND = "com.isiteki.app.focus.EXTEND"
    const val ACTION_DISMISSED = "com.isiteki.app.focus.DISMISSED"

    const val EXTRA_HABIT = "focus_habit"
    const val EXTRA_SESSION = "focus_session"
    const val EXTRA_REVISION = "focus_revision"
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

    private val ACTIONS = mapOf(
        ACTION_END to FocusAction.END,
        ACTION_PAUSE to FocusAction.PAUSE,
        ACTION_RESUME to FocusAction.RESUME,
        ACTION_DONE to FocusAction.DONE,
        ACTION_EXTEND to FocusAction.EXTEND,
        ACTION_DISMISSED to FocusAction.DISMISSED,
    )

    /** La acción de dominio de una emisión, o `null` si no es del enfoque. */
    fun actionOf(intent: Intent): FocusAction? = ACTIONS[intent.action]

    /** La versión de la sesión que lleva una emisión, o `null` si le falta. */
    fun refOf(intent: Intent): FocusRef? {
        val session = intent.getStringExtra(EXTRA_SESSION) ?: return null
        val revision = intent.getIntExtra(EXTRA_REVISION, -1).takeIf { it >= 0 } ?: return null
        return FocusRef(session, revision)
    }

    /**
     * Botón que emite [action] hacia [receiver] para la versión [ref] en los datos de [mode]. La URI
     * lleva el modo, la sesión y la revisión: cada versión tiene su propio `PendingIntent`, así que
     * publicar otra nunca reescribe los extras del botón de una notificación anterior.
     */
    fun actionIntent(context: Context, receiver: Class<*>, action: String, mode: String, ref: FocusRef): PendingIntent {
        val uri = "isiteki://focus/$action/$mode/${Uri.encode(ref.sessionId)}/${ref.revision}"
        val intent = Intent(context, receiver).setAction(action).setData(uri.toUri()).putRef(mode, ref)
        return PendingIntent.getBroadcast(context, uri.hashCode(), intent, FLAGS)
    }

    /**
     * La alarma de fin de los datos de [mode]: una sola por modo (misma URI), así que programar otra
     * la sustituye y cancelar no necesita saber cuál era. La versión ([ref]) va en los extras.
     */
    fun alarmIntent(context: Context, receiver: Class<*>, mode: String, ref: FocusRef? = null): Intent =
        Intent(context, receiver).setAction(ACTION_END).setData("isiteki://focus/$ACTION_END/$mode".toUri())
            .apply { ref?.let { putRef(mode, it) } }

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

    private fun Intent.putRef(mode: String, ref: FocusRef): Intent =
        putExtra(EXTRA_MODE, mode).putExtra(EXTRA_SESSION, ref.sessionId).putExtra(EXTRA_REVISION, ref.revision)

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
}
