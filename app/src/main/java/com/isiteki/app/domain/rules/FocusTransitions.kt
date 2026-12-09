package com.isiteki.app.domain.rules

// Transiciones del enfoque (D-032, revisión de Codex 1 y 3). Cada sesión tiene un id propio y una
// revisión que sube en cada pausa, reanudación o `+5 MIN`. Los botones de las notificaciones y la
// alarma llevan ese par ([FocusRef]): si llegan tarde (otra sesión u otra revisión), caducaron y se
// descartan sin efectos. Funciones puras: el ahora (reloj real) lo da quien llama.

/** Una versión concreta de una sesión: su id y su revisión. */
data class FocusRef(val sessionId: String, val revision: Int)

/** Lo que se pide a la sesión: explícito, nunca «alternar» (dos toques no se anulan). */
enum class FocusCommand {
    PAUSE,
    RESUME,

    /** `+5 MIN`: solo con el tiempo cumplido, una vez por cada final. */
    EXTEND,
}

/** Si [session] es la sesión [sessionId], en cualquier revisión (`HECHO` y `NO` desde la app). */
fun isSameFocus(session: FocusSession?, sessionId: String): Boolean = session != null && session.id == sessionId

/** Si [session] es exactamente la versión de [ref]: si no, el evento caducó. */
fun isCurrentFocus(session: FocusSession?, ref: FocusRef): Boolean =
    session != null && session.id == ref.sessionId && session.revision == ref.revision

/**
 * [command] sobre [session] en [now], pedido viendo la versión [ref]. Devuelve la sesión nueva, con
 * la revisión siguiente, o `null` si no se aplica: otra versión (evento caducado), `PAUSE` en pausa o
 * con el tiempo cumplido, `RESUME` sin pausa, o `EXTEND` sin el tiempo cumplido. Así dos toques
 * seguidos de `PAUSAR` no deshacen la pausa y dos de `+5 MIN` sobre el mismo fin suman 5, no 10.
 */
fun applyFocusCommand(session: FocusSession, ref: FocusRef, command: FocusCommand, now: Long): FocusSession? {
    if (!isCurrentFocus(session, ref)) return null
    val next = when (command) {
        FocusCommand.PAUSE -> session.takeIf { !it.isPaused && !it.isFinished(now) }?.pause(now)
        FocusCommand.RESUME -> session.takeIf { it.isPaused }?.resume(now)
        FocusCommand.EXTEND -> session.takeIf { !it.isPaused && it.isFinished(now) }?.extend(now)
    }
    return next?.copy(revision = session.revision + 1)
}

/**
 * El usuario quitó la actualización en vivo de la sesión [sessionId] (revisión de Codex 7): se
 * recuerda para esa sesión, sin cambiar la revisión (no es una transición del tiempo). `null` si la
 * sesión en curso es otra o ya estaba anotado.
 */
fun dismissLiveUpdate(session: FocusSession, sessionId: String): FocusSession? =
    if (session.id != sessionId || session.liveUpdateDismissed) null else session.copy(liveUpdateDismissed = true)

/**
 * Si la alarma de fin de [ref] avisa de [session] en [now]: la misma versión (sin pausa ni `+5 MIN`
 * después), corriendo y con el tiempo cumplido.
 */
fun isCurrentFocusEnd(session: FocusSession?, ref: FocusRef, now: Long): Boolean =
    session != null && isCurrentFocus(session, ref) && !session.isPaused && session.isFinished(now)
