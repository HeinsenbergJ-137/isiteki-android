package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.FocusSession

// Gancho de la notificación fijada del enfoque (D-032). La etapa 1 solo lo llama; la notificación
// (canal `enfoque`, cuenta atrás del sistema y aviso de fin) lo implementa la etapa 2.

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

/** Sin notificación (etapa 1 y tests). */
object SilentFocusNotifier : FocusNotifier {
    override fun onFocus(event: FocusEvent, session: FocusSession, habitTitle: String) = Unit
}
