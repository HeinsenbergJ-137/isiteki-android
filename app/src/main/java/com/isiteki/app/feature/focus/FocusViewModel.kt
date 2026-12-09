package com.isiteki.app.feature.focus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.FocusEvent
import com.isiteki.app.domain.repository.FocusNotifier
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.domain.time.focusClock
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
 * sale siempre de `remaining(now)` con el reloj de pared: si la app muere, al volver sigue bien.
 * El temporizador no registra nada solo: `HECHO` usa la ruta de siempre (`markDone`, D-015).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FocusViewModel(
    private val focus: FocusRepository,
    private val journal: JournalRepository,
    private val logs: HabitLogRepository,
    private val notifier: FocusNotifier,
    private val dates: DateProvider,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ViewModel() {

    private val transient = MutableStateFlow(FocusTransient())

    /** Última sesión vista: los eventos parten de ella. */
    private var latest: FocusSession? = null

    /** Sesión cuyo final ya se avisó (FINISHED una sola vez). */
    private var finishedNotified: FocusSession? = null

    private val clock = focus.observe().flatMapLatest { session -> dates.focusClock(session).map { session to it } }

    val state: StateFlow<FocusUiState> = combine(clock, journal.observe(), transient) { (session, now), j, t ->
        latest = session
        focusUiState(session, j, now, t, zone())
    }.onEach { s -> if (s.finished) notifyFinished() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FocusUiState())

    /** `PAUSAR` / `SEGUIR`. */
    fun togglePause() {
        val session = latest ?: return
        if (transient.value.busy) return
        change(session, if (session.isPaused) FocusEvent.RESUMED else FocusEvent.PAUSED) { s, now ->
            if (s.isPaused) s.resume(now) else s.pause(now)
        }
    }

    /** `+5 MIN` cuando se cumple el tiempo. */
    fun extend() {
        val session = latest ?: return
        if (transient.value.busy) return
        change(session, FocusEvent.EXTENDED) { s, now -> s.extend(now) }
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
            guarded {
                val exit = when (val result = logs.markDone(session.habitId, session.date)) {
                    is DoneResult.Created -> FocusExit.Logged(session.habitId, session.date)
                    DoneResult.AlreadyDone -> FocusExit.Closed("Ya estaba hecho.")
                    DoneResult.UnknownHabit -> FocusExit.Closed()
                    is DoneResult.Rejected -> rejected(result.reason) ?: return@guarded
                }
                finish(session, exit)
            }
        }
    }

    /** `NO`: cierra la sesión sin registrar nada. */
    fun notDone() {
        val session = latest ?: return
        if (!claim()) return
        viewModelScope.launch { guarded { finish(session, FocusExit.Closed()) } }
    }

    fun onNoticeShown() = transient.update { it.copy(notice = null) }

    /** Un día que aún no llega (reloj atrás) se podrá marcar luego: la sesión sigue. Lo demás la cierra. */
    private fun rejected(reason: LogCheck): FocusExit? {
        if (reason == LogCheck.FUTURE) {
            transient.update { it.copy(busy = false, notice = focusNoticeFor(reason)) }
            return null
        }
        return FocusExit.Closed(focusNoticeFor(reason))
    }

    private suspend fun finish(session: FocusSession, exit: FocusExit) {
        focus.end(session.habitId)
        notifier.onFocus(FocusEvent.ENDED, session, title(session))
        transient.update { it.copy(exit = exit) }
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

    private fun change(session: FocusSession, event: FocusEvent, update: (FocusSession, Long) -> FocusSession) {
        viewModelScope.launch {
            guarded {
                val now = dates.realNowMillis()
                val changed = focus.update(session.habitId) { update(it, now) } ?: return@guarded
                notifier.onFocus(event, changed, title(changed))
            }
        }
    }

    private fun notifyFinished() {
        val session = latest ?: return
        if (finishedNotified == session) return
        finishedNotified = session
        viewModelScope.launch { notifier.onFocus(FocusEvent.FINISHED, session, title(session)) }
    }

    private suspend fun title(session: FocusSession): String = journal.observe().first().habits
        .firstOrNull { it.habit.id == session.habitId }
        ?.let { habitOn(it.habit, session.date).title } ?: "Enfoque"
}
