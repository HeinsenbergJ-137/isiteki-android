package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.FocusSession
import kotlinx.coroutines.flow.Flow

// Contrato de la sesión de enfoque (D-032). Es estado local del dispositivo, no historia: vive en
// DataStore (el del modo activo, D-019), sin tabla y sin sync. Solo hay una sesión a la vez.

/** Resultado de empezar una sesión. */
sealed interface FocusStartResult {
    data class Started(val session: FocusSession) : FocusStartResult

    /** Ya había otra sesión: no se toca y se devuelve. */
    data class Busy(val current: FocusSession) : FocusStartResult
}

interface FocusRepository {
    /** La sesión en curso, o `null`. */
    fun observe(): Flow<FocusSession?>

    /** Guarda [session] solo si no hay ninguna, en una sola escritura (dos toques no crean dos). */
    suspend fun start(session: FocusSession): FocusStartResult

    /**
     * Cambia la sesión en curso con [change] (pausar, seguir, alargar) en una sola escritura y la
     * devuelve. `null` si ya no hay sesión de [habitId] (otra pantalla la terminó).
     */
    suspend fun update(habitId: String, change: (FocusSession) -> FocusSession): FocusSession?

    /** Termina la sesión de [habitId] (`HECHO` o `NO`). Si la sesión es de otro hábito, no la toca. */
    suspend fun end(habitId: String)

    /** `Enfoque de 1 minuto` (solo DEPURACIÓN): en release siempre `false`, nadie lo enciende. */
    fun observeOneMinute(): Flow<Boolean>
}
