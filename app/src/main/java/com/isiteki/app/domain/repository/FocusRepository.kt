package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.FocusCheck
import com.isiteki.app.domain.rules.FocusSession
import kotlinx.coroutines.flow.Flow

// Contrato de la sesión de enfoque (D-032). Es estado local del dispositivo, no historia: vive en
// DataStore (el del modo activo, D-019), sin tabla y sin sync. Solo hay una sesión a la vez. Cada
// operación lee y escribe en una sola escritura atómica; el orden entre transiciones y notificación
// lo pone `FocusSync`.

/** Resultado de empezar una sesión. */
sealed interface FocusStartResult {
    data class Started(val session: FocusSession) : FocusStartResult

    /** Ya había otra sesión: no se toca y se devuelve. */
    data class Busy(val current: FocusSession) : FocusStartResult

    /** La comprobación final, dentro de la escritura, ya no dejaba empezar ([check]). */
    data class Rejected(val check: FocusCheck) : FocusStartResult
}

interface FocusRepository {
    /** La sesión en curso, o `null`. */
    fun observe(): Flow<FocusSession?>

    /**
     * Guarda [session] solo si no hay ninguna y [recheck], evaluado dentro de la misma escritura,
     * sigue diciendo `OK` (dos toques no crean dos sesiones).
     */
    suspend fun start(session: FocusSession, recheck: suspend () -> FocusCheck = { FocusCheck.OK }): FocusStartResult

    /**
     * Cambia la sesión en curso con [change] en una sola escritura y la devuelve. `null` si no hay
     * sesión o [change] la rechaza (devuelve `null`): entonces no se escribe nada.
     */
    suspend fun update(change: (FocusSession) -> FocusSession?): FocusSession?

    /** Termina la sesión [sessionId] (`HECHO` o `NO`). Si la sesión en curso es otra, no la toca. */
    suspend fun end(sessionId: String)

    /** `Enfoque de 1 minuto` (solo DEPURACIÓN): en release siempre `false`, nadie lo enciende. */
    fun observeOneMinute(): Flow<Boolean>
}
