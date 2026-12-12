package com.isiteki.app.data.reminders

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

/**
 * Acciones y extras de los avisos (D-029): las alarmas, los botones de la notificación y la pantalla
 * que abre al tocarla. Solo llevan ids, fechas, el instante programado y el modo: el contenido se
 * recalcula al sonar.
 */
object ReminderIntents {
    const val ACTION_FIRE = "com.isiteki.app.reminder.FIRE"
    const val ACTION_REFRESH = "com.isiteki.app.reminder.REFRESH"
    const val ACTION_DONE = "com.isiteki.app.reminder.DONE"
    const val ACTION_SNOOZE = "com.isiteki.app.reminder.SNOOZE"

    /** Calla una alarma que lleva sonando `ALARM_RING_MINUTES` (D-042): queda en la bandeja, sin sonido. */
    const val ACTION_QUIET = "com.isiteki.app.reminder.QUIET"

    const val EXTRA_ID = "reminder_id"
    const val EXTRA_DATE = "reminder_date"
    const val EXTRA_HABIT = "reminder_habit"

    /** Tarea del aviso (D-041), en lugar de [EXTRA_HABIT]. */
    const val EXTRA_TASK = "reminder_task"

    /** Hora `HH:mm` que anunciaba el aviso de una tarea: sus botones la comparan con la tarea de ahora. */
    const val EXTRA_TIME = "reminder_time"
    const val EXTRA_TITLE = "reminder_title"

    /** Texto del aviso y si aún cabe `+10 MIN`: los muestra la pantalla de alarma (D-042). */
    const val EXTRA_TEXT = "reminder_text"
    const val EXTRA_CAN_SNOOZE = "reminder_can_snooze"

    /** Instante del aviso al programarlo (en la línea de tiempo de su modo) y modo de datos (D-019). */
    const val EXTRA_AT = "reminder_at"
    const val EXTRA_MODE = "reminder_mode"

    /** Pantalla que abre la notificación (`ReminderTarget`) y su día, para `MainActivity`. */
    const val EXTRA_OPEN = "open_target"
    const val EXTRA_OPEN_DATE = "open_date"

    /** Código estable de la alarma y de la notificación de un aviso: sale de su id. */
    fun requestCode(id: String): Int = id.hashCode()

    /**
     * Intent explícito hacia [receiver] con [action] para el aviso [id]. La URI lo hace único por aviso
     * y acción (Android compara acción, datos y componente, no los extras).
     */
    fun broadcast(context: Context, receiver: Class<*>, action: String, id: String): Intent =
        Intent(context, receiver).setAction(action).setData("isiteki://reminder/$action/${Uri.encode(id)}".toUri())
}
