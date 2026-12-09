package com.isiteki.app.feature.focus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.rules.FocusCommand
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.domain.time.focusClock
import com.isiteki.app.domain.usecase.FocusDone
import com.isiteki.app.domain.usecase.FocusSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

/**
 * Pantalla de enfoque (D-032). La cuenta atrás marca el ritmo cada segundo, pero lo que se pinta
 * sale siempre de `remaining(now)` con el reloj de pared real: si la app muere, al volver sigue bien.
 * El temporizador no registra nada solo: `HECHO` usa la ruta de siempre (`markDone`, D-015). Cada
 * cambio pasa por [FocusSync], con la versión de la sesión que se ve: un toque repetido o tardío
 * no hace nada.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FocusViewModel(
    private val focus: FocusRepository,
    journal: JournalRepository,
    private val sync: FocusSync,
    private val dates: DateProvider,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ViewModel() {

    private val transient = MutableStateFlow(FocusTransient())

    /** Última sesión vista: los eventos parten de ella. */
    private var latest: FocusSession? = null

    /** Sesión cuyo final ya se avisó (una sola vez por versión). */
    private var finishedNotified: FocusSession? = null

    private val clock = focus.observe().flatMapLatest { session -> dates.focusClock(session).map { session to it } }

    val state: StateFlow<FocusUiState> = combine(clock, journal.observe(), transient) { (session, now), j, t ->
        latest = session
        focusUiState(session, j, now, t, zone())
    }.onEach { s -> if (s.finished) notifyFinished() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FocusUiState())

    /** `PAUSAR` / `SEGUIR`: un comando explícito según lo que se ve. */
    fun togglePause() {
        val session = latest ?: return
        command(session, if (session.isPaused) FocusCommand.RESUME else FocusCommand.PAUSE)
    }

    /** `+5 MIN` cuando se cumple el tiempo: una vez por cada final. */
    fun extend() {
        command(latest ?: return, FocusCommand.EXTEND)
    }

    /** `TERMINAR`: hoja `Llevas 18 min. ¿Lo marcas como hecho?`, sin reproches. */
    fun askFinish() {
        // Se lee la sesión guardada: desde la notificación, la pantalla aún puede estar cargando.
        viewModelScope.launch {
            val session = focus.observe().first() ?: return@launch
            transient.update { it.copy(confirm = confirmText(session.elapsedMinutes(dates.realNowMillis()))) }
        }
    }

    fun dismissFinish() = transient.update { it.copy(confirm = null) }

    /** `HECHO`: registra por la ruta de siempre en el día de la sesión y la cierra. */
    fun done() {
        val session = latest ?: return
        if (!claim()) return
        viewModelScope.launch {
            guarded { exitFor(sync.done(session.id))?.let { exit -> transient.update { it.copy(exit = exit) } } }
        }
    }

    /** `NO`: cierra la sesión sin registrar nada. */
    fun notDone() {
        val session = latest ?: return
        if (!claim()) return
        viewModelScope.launch {
            guarded {
                sync.close(session.id)
                transient.update { it.copy(exit = FocusExit.Closed()) }
            }
        }
    }

    fun onNoticeShown() = transient.update { it.copy(notice = null) }

    /** Cómo se sale tras `HECHO`; `null` si la sesión sigue (día que aún no llega) o ya era otra. */
    private fun exitFor(result: FocusDone): FocusExit? = when (result) {
        is FocusDone.Logged -> FocusExit.Logged(result.habitId, result.date)
        FocusDone.AlreadyDone -> FocusExit.Closed("Ya estaba hecho.")
        FocusDone.UnknownHabit -> FocusExit.Closed()
        is FocusDone.Rejected -> rejected(result.reason)
        FocusDone.Stale -> {
            // Otra pantalla ya la cerró: la pantalla se va sola (`gone`).
            transient.update { it.copy(busy = false) }
            null
        }
    }

    /** Un día que aún no llega (reloj atrás) se podrá marcar luego: la sesión sigue. Lo demás la cierra. */
    private fun rejected(reason: LogCheck): FocusExit? {
        if (reason == LogCheck.FUTURE) {
            transient.update { it.copy(busy = false, notice = focusNoticeFor(reason)) }
            return null
        }
        return FocusExit.Closed(focusNoticeFor(reason))
    }

    /** Guarda síncrona contra el doble toque: solo una escritura a la vez. */
    private fun claim(): Boolean {
        if (transient.value.busy) return false
        transient.update { it.copy(busy = true, confirm = null) }
        return true
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            transient.update { it.copy(busy = false, notice = "No se pudo guardar. Vuelve a tocar.") }
        }
    }

    /** [command] sobre la versión [session] que se ve: si ya cambió (doble toque), no hace nada. */
    private fun command(session: FocusSession, command: FocusCommand) {
        if (transient.value.busy) return
        viewModelScope.launch { guarded { sync.command(session.ref, command) } }
    }

    private fun notifyFinished() {
        val session = latest ?: return
        if (finishedNotified == session) return
        finishedNotified = session
        viewModelScope.launch { sync.onFinished(session.ref) }
    }
}
