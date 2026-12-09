package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.FocusNotificationView
import com.isiteki.app.domain.rules.FocusRef

// Salidas del enfoque hacia Android (D-032). Las decide `FocusSync` (domain/usecase); Android solo
// pinta ([FocusNotificationPoster]) y programa la alarma ([FocusEndAlarm]). Cada botón y la alarma
// llevan la versión de la sesión ([FocusRef]) y el modo de datos: lo que vuelve por ellos entra en
// `FocusSync.handle` como un [FocusAction].

/** Lo que llega desde una notificación o la alarma del enfoque. */
enum class FocusAction {
    /** Suena la alarma de fin. */
    END,
    PAUSE,
    RESUME,

    /** `+5 MIN` del aviso de fin. */
    EXTEND,

    /** `HECHO` del aviso de fin. */
    DONE,

    /** El usuario quitó la actualización en vivo (`setDeleteIntent`). */
    DISMISSED,
}

/** Notificaciones del enfoque (data): solo pintan lo que decide el dominio. */
interface FocusNotificationPoster {
    /** Notificación fijada (canal `enfoque`) de la versión [ref] con [view]; con `PAUSAR`/`SEGUIR` y `TERMINAR`. */
    fun showOngoing(ref: FocusRef, view: FocusNotificationView)

    fun cancelOngoing()

    /** Aviso de fin `Tiempo cumplido. ¿Lo marcas?` de la versión [ref] con `HECHO` y `+5 MIN`; suena solo con [sound]. */
    fun showEnd(ref: FocusRef, title: String, sound: Boolean)

    /** El aviso de fin pasa a [text] (`Hecho. +45 min`), sin sonido, y se cierra a los 4 s. */
    fun showEndResult(title: String, text: String)

    fun cancelEnd()
}

/** Alarma del fin del enfoque (data, AlarmManager). Solo hay una: programar otra sustituye a la anterior. */
interface FocusEndAlarm {
    /** Suena en [realAtMillis] (reloj real) para la versión [ref] de la sesión. */
    fun schedule(realAtMillis: Long, ref: FocusRef)

    fun cancel()
}
