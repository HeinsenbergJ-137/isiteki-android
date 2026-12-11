package com.isiteki.app.feature.month

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.DayNoteRepository
import com.isiteki.app.domain.repository.DayNoteResult
import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LifeMarkRepository
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.MonthPlanRepository
import com.isiteki.app.domain.repository.MonthPlanResult
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.NEW_HABIT_DEFAULTS
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.isMonthPlanEditable
import com.isiteki.app.domain.rules.limitBestOfDay
import com.isiteki.app.domain.rules.mantraInput
import com.isiteki.app.domain.rules.normalizeBestOfDay
import com.isiteki.app.domain.rules.normalizeLine
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.ui.components.EditorUi
import com.isiteki.app.ui.components.SystemNoticeUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minusMonth
import kotlinx.datetime.plusMonth
import kotlinx.datetime.yearMonth

/**
 * Mes al estilo del método (D-031): cuadrícula días × hábitos, sueño, lo mejor del día, mantra y
 * objetivos, «Hábitos del mes» (el sitio donde se crean, editan, archivan y reordenan) y VIDA.
 */
class MonthViewModel(
    private val dates: DateProvider,
    journal: JournalRepository,
    dayPlans: DayPlanRepository,
    private val monthPlans: MonthPlanRepository,
    private val dayNotes: DayNoteRepository,
    private val logs: HabitLogRepository,
    private val habits: HabitRepository,
    settings: SettingsRepository,
    lifeMarks: LifeMarkRepository,
) : ViewModel() {

    private val transient = MutableStateFlow(MonthTransient())
    private var noticeId = 0L
    private val inFlight = mutableSetOf<String>()

    private val sources = combine(
        journal.observe(),
        dayPlans.observePlans(),
        monthPlans.observePlans(),
        settings.observe(),
        lifeMarks.observeMarks(),
    ) { j, p, m, s, marks ->
        MonthSources(j, p, m, s, marks).also { latest = it }
    }

    /** Datos del último estado (marcas y nacimiento para VIDA). */
    private var latest: MonthSources? = null

    val state: StateFlow<MonthUiState> = combine(sources, transient, ::monthUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthUiState())

    /** Fechas marcadas en VIDA (D-039). */
    internal val marks = MonthLifeMarks(
        scope = viewModelScope,
        marks = lifeMarks,
        transient = transient,
        life = { state.value.life },
        current = { latest?.lifeMarks.orEmpty() },
        birthDate = { latest?.journal?.profile?.birthDate },
        notice = ::notice,
    )

    // ---- Navegación ----

    fun selectTab(tab: MonthTab) = transient.update { it.copy(tab = tab) }

    fun previousMonth() = moveMonth(-1)

    fun nextMonth() {
        if (state.value.canGoNext) moveMonth(1)
    }

    private fun moveMonth(delta: Int) {
        val current = state.value.month ?: dates.today.value.yearMonth
        val target = if (delta > 0) current.plusMonth() else current.minusMonth()
        transient.update { it.copy(shown = target, selectedDay = null, selectedHabit = null, confirmArchive = false, leadPicker = false) }
    }

    // ---- Hoja del día ----

    fun openDay(index: Int) {
        val day = state.value.days.getOrNull(index) ?: return
        transient.update { it.copy(selectedDay = day.date) }
    }

    fun closeDay() = transient.update { it.copy(selectedDay = null) }

    /** Marca o desmarca un hábito de la hoja del día; el repositorio revalida la ventana (`checkLog`). */
    fun toggleDayHabit(habitId: String, done: Boolean) {
        val sheet = state.value.daySheet ?: return
        if (sheet.habits.none { it.id == habitId && it.markable }) return
        if (!inFlight.add(habitId)) return
        viewModelScope.launch {
            try {
                val result = logs.setDone(habitId, sheet.date, done)
                if (result is LogResult.Rejected) notice(logCheckText(result.reason))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice(SAVE_FAILED)
            } finally {
                inFlight.remove(habitId)
            }
        }
    }

    // ---- Hoja del hábito ----

    fun openHabitSheet(habitId: String) = transient.update { it.copy(selectedHabit = habitId, confirmArchive = false) }

    fun closeHabitSheet() = transient.update { it.copy(selectedHabit = null, confirmArchive = false) }

    /** `EDITAR` en la hoja del hábito: la cierra y abre la hoja de edición de siempre. */
    fun editFromSheet() {
        val id = state.value.habitSheet?.takeIf { it.canEdit }?.id ?: return
        closeHabitSheet()
        openHabit(id)
    }

    /** `ARCHIVAR` en la hoja del hábito: el primer toque pide confirmación, el segundo archiva. */
    fun archiveFromSheet() {
        val sheet = state.value.habitSheet?.takeIf { it.canEdit } ?: return
        if (!sheet.confirmArchive) {
            transient.update { it.copy(confirmArchive = true) }
            return
        }
        closeHabitSheet()
        write { habits.archive(sheet.id) == HabitWriteResult.Ok }
    }

    // ---- Mantra, objetivos y lo mejor del día ----

    /**
     * Guarda el mantra de [month] al salir del campo: solo el mes en curso (`isMonthPlanEditable`).
     * El mes viaja con el texto: si se cambia de mes con el campo abierto, se guarda en el suyo.
     */
    fun saveMantra(month: YearMonth, text: String) {
        if (!isMonthPlanEditable(month, dates.currentDate())) return
        val value = normalizeLine(mantraInput(text))
        val s = state.value
        if (s.month == month && value == s.mantra) return
        write { monthPlans.setMantra(month, value) == MonthPlanResult.Ok }
    }

    // ---- Protagonista (D-039) ----

    fun openLeadPicker() {
        if (state.value.leadEditable) transient.update { it.copy(leadPicker = true) }
    }

    fun closeLeadPicker() = transient.update { it.copy(leadPicker = false) }

    /** Elige [habitId] protagonista del mes en curso, o lo quita con `null`. No da horas ni toca la racha. */
    fun setLead(habitId: String?) {
        val s = state.value
        val month = s.month ?: return
        transient.update { it.copy(leadPicker = false) }
        if (!s.leadEditable || habitId == s.lead?.id) return
        write { monthPlans.setLead(month, habitId) == MonthPlanResult.Ok }
    }

    /** Marca o desmarca el objetivo [slot]. No da horas ni toca la racha. Solo el mes en curso. */
    fun toggleGoal(slot: Int) {
        val s = state.value
        val month = s.month ?: return
        val goal = s.goals.firstOrNull { it.slot == slot } ?: return
        if (!s.goalsEditable) return
        write { monthPlans.setGoalDone(month, slot, !goal.done) == MonthPlanResult.Ok }
    }

    /** Guarda «lo mejor del día» de [date] al salir de la línea: hoy, o ayer mientras siga abierto. */
    fun saveBestOfDay(date: LocalDate, text: String) {
        // Fuera del mes mostrado (se cambió de mes con la línea abierta) decide el repositorio (`checkDayNote`).
        val line = state.value.bestOfDay.firstOrNull { it.date == date }
        if (line != null && !line.editable) return
        val value = normalizeBestOfDay(limitBestOfDay(text))
        if (line != null && value.orEmpty() == line.text) return
        viewModelScope.launch {
            try {
                if (dayNotes.setBestOfDay(date, value) is DayNoteResult.Rejected) notice("Ese día ya está cerrado.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice(SAVE_FAILED)
            }
        }
    }

    // ---- Hábitos del mes ----

    fun reorder(habitIds: List<String>) = write(onDone = { ok ->
        if (!ok) transient.update { it.copy(reorderFailures = it.reorderFailures + 1) }
    }) { habits.reorder(habitIds) == HabitWriteResult.Ok }

    fun openNewHabit() = transient.update { it.copy(editor = EditorUi(null, NEW_HABIT_DEFAULTS, validateHabitDraft(NEW_HABIT_DEFAULTS))) }

    fun openHabit(habitId: String) {
        viewModelScope.launch {
            val item = habits.observeHabits().first().firstOrNull { it.habit.id == habitId } ?: return@launch
            val draft = draftOf(item, dates.currentDate())
            transient.update { it.copy(editor = EditorUi(habitId, draft, validateHabitDraft(draft))) }
        }
    }

    fun updateEditor(value: HabitDraft) {
        val cleaned = value.copy(name = habitNameInput(value.name))
        transient.update { t -> t.copy(editor = t.editor?.copy(draft = cleaned, errors = validateHabitDraft(cleaned))) }
    }

    fun dismissEditor() = transient.update { it.copy(editor = null) }

    fun saveEditor() {
        val editor = transient.value.editor ?: return
        if (!editor.canSave) return
        transient.update { it.copy(editor = editor.copy(saving = true)) }
        write(onDone = { ok -> transient.update { t -> t.copy(editor = if (ok) null else t.editor?.copy(saving = false)) } }) {
            val result = editor.habitId?.let { habits.update(it, editor.draft) } ?: habits.create(editor.draft)
            result == HabitWriteResult.Ok
        }
    }

    fun askArchive() = transient.update { t -> t.copy(editor = t.editor?.copy(confirmArchive = true)) }

    fun cancelArchive() = transient.update { t -> t.copy(editor = t.editor?.copy(confirmArchive = false)) }

    fun confirmArchive() {
        val id = transient.value.editor?.habitId ?: return
        transient.update { it.copy(editor = null) }
        write { habits.archive(id) == HabitWriteResult.Ok }
    }

    fun onNoticeShown(id: Long) = transient.update { if (it.notice?.id == id) it.copy(notice = null) else it }

    // ---- Guardado ----

    /** Escribe y, si no salió bien, baja `No se pudo guardar.`. La pantalla queda reintentable. */
    private fun write(onDone: (Boolean) -> Unit = {}, block: suspend () -> Boolean) {
        viewModelScope.launch {
            val ok = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            onDone(ok)
            if (!ok) notice(SAVE_FAILED)
        }
    }

    private fun notice(text: String) = transient.update { it.copy(notice = SystemNoticeUi(++noticeId, text)) }
}

private const val SAVE_FAILED = "No se pudo guardar."

/** Por qué no se pudo marcar desde la hoja del día. */
internal fun logCheckText(check: LogCheck): String = when (check) {
    LogCheck.OK -> SAVE_FAILED
    LogCheck.FUTURE -> "Ese día aún no ha llegado."
    LogCheck.OUT_OF_WINDOW -> "Ese día ya está cerrado."
    LogCheck.DAY_CLOSED_BY_REVIEW -> "Ese día ya está cerrado."
    LogCheck.NOT_SCHEDULED -> "Ese día no tocaba."
}
