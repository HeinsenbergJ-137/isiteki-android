package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.FocusNotificationView
import com.isiteki.app.domain.rules.FocusSession

// Gancho de la notificación fijada del enfoque (D-032). Lo implementa `FocusSync` (domain/usecase),
// que decide qué mostrar y cuándo suena el fin; Android solo pinta ([FocusNotificationPoster]) y
// programa la alarma ([FocusEndAlarm]).

/** Qué le pasó a la sesión. */
enum class FocusEvent {
    STARTED,
    PAUSED,
    RESUMED,

    /** `+5 MIN`: termina más tarde. */
    EXTENDED,

    /** El tiempo se cumplió con la pantalla de enfoque abierta. */
    FINISHED,

    /** La sesión se cerró (`HECHO` o `NO`): ya no hay nada que mostrar. */
    ENDED,
}

interface FocusNotifier {
    /** [session] tras [event]; [habitTitle] es el nombre del hábito ese día (`Entrenar`). */
    fun onFocus(event: FocusEvent, session: FocusSession, habitTitle: String)
}

/** Sin notificación (tests). */
object SilentFocusNotifier : FocusNotifier {
    override fun onFocus(event: FocusEvent, session: FocusSession, habitTitle: String) = Unit
}

/** Notificaciones del enfoque (data): solo pintan lo que decide el dominio. */
interface FocusNotificationPoster {
    /** Notificación fijada (canal `enfoque`) con [view]; con `PAUSAR`/`SEGUIR` y `TERMINAR`. */
    fun showOngoing(habitId: String, view: FocusNotificationView)

    fun cancelOngoing()

    /** Aviso de fin `Tiempo cumplido. ¿Lo marcas?` con `HECHO` y `+5 MIN`; suena solo con [sound]. */
    fun showEnd(habitId: String, title: String, sound: Boolean)

    /** El aviso de fin pasa a [text] (`Hecho. +45 min`), sin sonido, y se cierra a los 4 s. */
    fun showEndResult(title: String, text: String)

    fun cancelEnd()
}

/** Alarma del fin del enfoque (data, AlarmManager). Solo hay una: programar otra sustituye a la anterior. */
interface FocusEndAlarm {
    /**
     * Suena en [realAtMillis] (reloj real) para la sesión de [habitId] que termina en [endsAtMillis]
     * (línea de tiempo del modo, para descartarla si la sesión cambió).
     */
    fun schedule(realAtMillis: Long, habitId: String, endsAtMillis: Long)

    fun cancel()
}
