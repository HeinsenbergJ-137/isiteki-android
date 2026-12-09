package com.isiteki.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.earnedLogs
import com.isiteki.app.domain.rules.weekCompletion
import com.isiteki.app.domain.rules.weekStart
import com.isiteki.app.ui.formatShortDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Sección DEPURACIÓN (D-019). `null` en la compilación release: la sección no se muestra. */
data class DebugUi(
    val testMode: Boolean,
    /** `MAR 08 DIC (+6 días)`. */
    val simulatedDate: String = "",
    /** `RACHA 6 · RÉCORD 6 · ESCUDO ◆ · SEMANA 69 %`. */
    val status: String = "",
    val scenarios: List<ScenarioInfo> = emptyList(),
    val confirmReset: Boolean = false,
    /** Escribiendo: los botones se apagan hasta que termine. */
    val busy: Boolean = false,
    val error: String? = null,
)

data class SettingsUiState(val debug: DebugUi? = null)

/** Efectos de un solo uso que solo la app puede hacer (cambiar de base y volver a abrir la interfaz). */
sealed interface SettingsEffect {
    data class SwitchTestMode(val enabled: Boolean) : SettingsEffect
    data object RestartUi : SettingsEffect
}

private data class DebugTransient(val confirmReset: Boolean = false, val busy: Boolean = false, val error: String? = null)

class SettingsViewModel(private val debug: DebugTools?, journal: JournalRepository) : ViewModel() {

    private val transient = MutableStateFlow(DebugTransient())

    private val _effect = MutableStateFlow<SettingsEffect?>(null)
    val effect: StateFlow<SettingsEffect?> = _effect

    val state: StateFlow<SettingsUiState> = if (debug == null) {
        MutableStateFlow(SettingsUiState())
    } else {
        combine(journal.observe(), debug.observeOffsetDays(), transient) { j, offset, t ->
            val progress = computeProgress(j.habits, j.logs, j.reviews, j.today)
            // Solo registros ya llegados (D-011): retroceder la fecha simulada no adelanta la semana.
            val week = weekCompletion(j.habits, earnedLogs(j.logs, j.today), weekStart(j.today))
            val shift = if (offset ==
                0
            ) {
                ""
            } else {
                " (${if (offset > 0) "+" else ""}$offset ${if (offset == 1 || offset == -1) "día" else "días"})"
            }
            SettingsUiState(
                DebugUi(
                    testMode = debug.isTestMode,
                    simulatedDate = formatShortDay(j.today) + shift,
                    status = "RACHA ${progress.streak.current} · RÉCORD ${progress.streak.best} · " +
                        "ESCUDO ${if (progress.streak.shieldAvailable) "◆" else "◇"} · " +
                        "SEMANA ${week.percent?.let { "$it %" } ?: "—"}${if (week.counts) " ✓" else ""}",
                    scenarios = debug.scenarios,
                    confirmReset = t.confirmReset,
                    busy = t.busy,
                    error = t.error,
                ),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(DebugUi(testMode = debug.isTestMode)))
    }

    fun setTestMode(enabled: Boolean) {
        if (debug == null || enabled == debug.isTestMode) return
        _effect.value = SettingsEffect.SwitchTestMode(enabled)
    }

    fun shiftDays(delta: Int) = run { it.shiftDays(delta) }

    fun resetSimulatedDate() = run { it.resetSimulatedDate() }

    fun loadScenario(id: String) = run(restart = true) { it.loadScenario(id) }

    fun askReset() {
        transient.value = transient.value.copy(confirmReset = true)
    }

    fun cancelReset() {
        transient.value = transient.value.copy(confirmReset = false)
    }

    fun confirmReset() {
        transient.value = transient.value.copy(confirmReset = false)
        run(restart = true) { it.resetRealData() }
    }

    fun onEffectHandled() {
        _effect.value = null
    }

    private fun run(restart: Boolean = false, action: suspend (DebugTools) -> Unit) {
        val tools = debug ?: return
        if (transient.value.busy) return
        transient.value = transient.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                action(tools)
                if (restart) _effect.value = SettingsEffect.RestartUi
                transient.value = transient.value.copy(busy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                transient.value = transient.value.copy(busy = false, error = e.message ?: "No se pudo.")
            }
        }
    }
}
