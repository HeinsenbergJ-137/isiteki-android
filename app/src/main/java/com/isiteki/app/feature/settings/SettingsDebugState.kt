package com.isiteki.app.feature.settings

import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.ReminderKind
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.earnedLogs
import com.isiteki.app.domain.rules.weekCompletion
import com.isiteki.app.domain.rules.weekStart
import com.isiteki.app.ui.formatShortDay
import com.isiteki.app.ui.formatTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

// Estado de la sección DEPURACIÓN de Ajustes (D-019), aparte del ViewModel.

/**
 * Lo que la sección DEPURACIÓN recuerda entre toques.
 *
 * @property reminders `Ver avisos programados` desplegado (una línea por aviso); `null` = plegado.
 * @property fired resultado de `Disparar el siguiente aviso ahora`.
 */
internal data class DebugTransient(
    val confirmReset: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val reminders: List<String>? = null,
    val fired: String? = null,
)

/** Sin avisos en la ventana de 36 h. */
internal const val NO_REMINDERS = "Ningún aviso en las próximas 36 h."

/** `MIÉ 09 DIC 07:00 · HÁBITO · Entrenar · 07:00`. */
internal fun reminderLine(reminder: Reminder): String {
    val kind = when (reminder.kind) {
        ReminderKind.HABIT -> "HÁBITO"
        ReminderKind.MORNING -> "MAÑANA"
        ReminderKind.EVENING -> "NOCHE"
        ReminderKind.TASK -> "TAREA"
    }
    return "${formatShortDay(reminder.date)} ${formatTime(reminder.time)} · $kind · ${reminder.title}"
}

/** Estado de DEPURACIÓN, o `null` en release (sin herramientas). */
internal fun debugUiFlow(debug: DebugTools?, journal: JournalRepository, transient: Flow<DebugTransient>): Flow<DebugUi?> {
    if (debug == null) return flowOf(null)
    return combine(journal.observe(), debug.observeOffsetDays(), debug.observeOneMinuteFocus(), transient) { j, offset, oneMinute, t ->
        val progress = computeProgress(j.habits, j.logs, j.reviews, j.today)
        // Solo registros ya llegados (D-011): retroceder la fecha simulada no adelanta la semana.
        val week = weekCompletion(j.habits, earnedLogs(j.logs, j.today), weekStart(j.today))
        val shift = when (offset) {
            0 -> ""
            1, -1 -> " (${if (offset > 0) "+" else ""}$offset día)"
            else -> " (${if (offset > 0) "+" else ""}$offset días)"
        }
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
            reminders = t.reminders,
            firedReminder = t.fired,
            oneMinuteFocus = oneMinute,
        )
    }
}
