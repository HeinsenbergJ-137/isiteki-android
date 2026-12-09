package com.isiteki.app.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.NEW_HABIT_DEFAULTS
import com.isiteki.app.domain.rules.completionMessage
import com.isiteki.app.domain.rules.dayCompletion
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.lateCompletionMessage
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.ui.components.EditorUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Pantalla Hoy: racha, hábitos del día y de la semana, horas y nivel en vivo. */
class TodayViewModel(
    private val journal: JournalRepository,
    private val logs: HabitLogRepository,
    private val habits: HabitRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val transient = MutableStateFlow(Transient())
    private var celebrationSeq = 0L
    private var latestSettings = LocalSettings()

    /** Hábitos vistos en el último estado (para abrir la hoja de edición). */
    private var latestHabits: List<HabitWithSchedules> = emptyList()

    /** Días ya celebrados en esta sesión: se reclaman antes de mostrar nada (dos toques seguidos, una celebración). */
    private val celebratedDays = mutableSetOf<LocalDate>()

    val state: StateFlow<TodayUiState> = combine(journal.observe(), settings.observe(), transient) { j, prefs, t ->
        latestSettings = prefs
        latestHabits = j.habits
        todayUiState(j, prefs, t)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    // ---- Marcar y desmarcar ----

    private val inFlight = mutableSetOf<String>()

    /**
     * Un toque en una fila. [date] y [done] son los de la fila que el usuario ve, no los del último
     * estado: a medianoche la lista pintada puede ser aún la de ayer (D-016). El dominio revalida
     * la fecha al escribir. [fromYesterdayTab]: el toque vino de la pestaña AYER, que siempre da la
     * celebración menor aunque un cambio de zona devuelva el reloj a ese día.
     */
    fun toggle(habitId: String, date: LocalDate, done: Boolean, fromYesterdayTab: Boolean = false) {
        // Un toque mientras se escribe el anterior partiría de un estado viejo: se ignora.
        if (!inFlight.add(habitId)) return
        viewModelScope.launch {
            try {
                val result = logs.setDone(habitId, date, done)
                when {
                    result is LogResult.Rejected -> notice(noticeFor(result.reason))
                    result == LogResult.Ok && done -> celebrate(habitId, date, fromYesterdayTab)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La transacción se deshizo: la marca sigue como estaba y se puede volver a tocar.
                notice("No se pudo guardar. Vuelve a tocar.")
            } finally {
                inFlight.remove(habitId)
            }
        }
    }

    /**
     * Celebra a partir del estado ya escrito, no del que había al tocar: los minutos y el área son
     * los congelados en el registro, y el «DÍA QUE CUENTA» sale aunque las dos últimas filas se
     * marquen tan seguidas que ninguna viera la otra.
     */
    private suspend fun celebrate(habitId: String, date: LocalDate, fromYesterdayTab: Boolean) {
        val after = journal.observe().first()
        val log = after.logs.firstOrNull { it.habitId == habitId && it.localDate == date } ?: return
        // Marcado tarde (ayer): recompensa menor, sin vibración y nunca «DÍA QUE CUENTA».
        val late = fromYesterdayTab || date < after.today
        val fullDay = !late &&
            date == after.today &&
            dayCompletion(after.habits, after.logs, date).isFull &&
            latestSettings.fullDayCelebratedOn != date &&
            celebratedDays.add(date)
        transient.value = transient.value.copy(
            micro = MicroCelebration(
                id = ++celebrationSeq,
                habitId = habitId,
                badge = "+${formatDuration(log.minutes.toLong())}",
                message = if (late) lateCompletionMessage(log.minutes, log.areaAtLog) else completionMessage(log.minutes, log.areaAtLog),
                late = late,
                date = date,
            ),
            fullDay = transient.value.fullDay || fullDay,
        )
        if (fullDay) settings.markFullDayCelebrated(date)
    }

    /** La fila ya vibró: no vuelve a vibrar si se recompone (p. ej., al deslizar entre pestañas). */
    fun onMicroHaptic(id: Long) {
        val micro = transient.value.micro ?: return
        if (micro.id == id) transient.value = transient.value.copy(micro = micro.copy(haptic = false))
    }

    fun onMicroShown(id: Long) {
        if (transient.value.micro?.id == id) transient.value = transient.value.copy(micro = null)
    }

    fun onFullDayShown() {
        transient.value = transient.value.copy(fullDay = false)
    }

    // ---- Hojas ----

    fun openStreakHelp() {
        transient.value = transient.value.copy(streakHelpOpen = true)
    }

    fun closeStreakHelp() {
        transient.value = transient.value.copy(streakHelpOpen = false)
    }

    fun openNewHabit() {
        transient.value = transient.value.copy(editor = EditorUi(null, NEW_HABIT_DEFAULTS, validateHabitDraft(NEW_HABIT_DEFAULTS)))
    }

    fun openEditHabit(habitId: String) {
        val today = state.value.date ?: return
        val item = latestHabits.firstOrNull { it.habit.id == habitId } ?: return
        val draft = draftOf(item, today)
        transient.value = transient.value.copy(editor = EditorUi(habitId, draft, validateHabitDraft(draft)))
    }

    fun updateDraft(draft: HabitDraft) {
        val editor = transient.value.editor ?: return
        val cleaned = draft.copy(name = habitNameInput(draft.name))
        transient.value = transient.value.copy(editor = editor.copy(draft = cleaned, errors = validateHabitDraft(cleaned)))
    }

    fun dismissEditor() {
        transient.value = transient.value.copy(editor = null)
    }

    fun saveEditor() {
        val editor = transient.value.editor ?: return
        if (!editor.canSave) return
        // En curso desde ya: un segundo toque en GUARDAR no crea otro hábito.
        transient.value = transient.value.copy(editor = editor.copy(saving = true))
        viewModelScope.launch {
            val result = try {
                editor.habitId?.let { habits.update(it, editor.draft) } ?: habits.create(editor.draft)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (result == HabitWriteResult.Ok) {
                transient.value = transient.value.copy(editor = null)
                if (!editor.isNew) settings.markEditHintSeen()
            } else {
                transient.value = transient.value.copy(editor = transient.value.editor?.copy(saving = false))
                notice("No se pudo guardar el hábito.")
            }
        }
    }

    fun askArchive() {
        val editor = transient.value.editor ?: return
        transient.value = transient.value.copy(editor = editor.copy(confirmArchive = true))
    }

    fun cancelArchive() {
        val editor = transient.value.editor ?: return
        transient.value = transient.value.copy(editor = editor.copy(confirmArchive = false))
    }

    fun confirmArchive() {
        val habitId = transient.value.editor?.habitId ?: return
        viewModelScope.launch {
            habits.archive(habitId)
            settings.markEditHintSeen()
            transient.value = transient.value.copy(editor = null)
        }
    }

    // ---- Avisos ----

    private fun notice(text: String) {
        transient.value = transient.value.copy(notice = text)
    }

    /** La pantalla ya mostró el aviso: se consume (efecto de un solo uso, ARCHITECTURE.md §3.5). */
    fun onNoticeShown() {
        transient.value = transient.value.copy(notice = null)
    }
}
