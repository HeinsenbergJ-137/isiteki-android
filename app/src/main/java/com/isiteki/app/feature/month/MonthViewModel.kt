package com.isiteki.app.feature.month

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.DayNoteRepository
import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LifeMarkRepository
import com.isiteki.app.domain.repository.MonthPlanRepository
import com.isiteki.app.domain.repository.MonthPlanResult
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.NEW_HABIT_DEFAULTS
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.isMonthPlanEditable
import com.isiteki.app.domain.rules.mantraInput
import com.isiteki.app.domain.rules.normalizeLine
import com.isiteki.app.domain.rules.previousWeek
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
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minusMonth
import kotlinx.datetime.plus
import kotlinx.datetime.plusMonth
import kotlinx.datetime.yearMonth

/**
 * Mes de un vistazo (D-040, sobre las reglas de D-031): SEMANA, MES, HÁBITOS (el único sitio donde se
 * crean, editan, archivan y reordenan) y VIDA. La pestaña sobrevive a recrear la pantalla ([savedState]).
 */
class MonthViewModel(
    private val dates: DateProvider,
    journal: JournalRepository,
    dayPlans: DayPlanRepository,
    private val monthPlans: MonthPlanRepository,
    dayNotes: DayNoteRepository,
    logs: HabitLogRepository,
    private val habits: HabitRepository,
    private val settings: SettingsRepository,
    lifeMarks: LifeMarkRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val transient = MutableStateFlow(
        MonthTransient(
            tab =
                savedState.get<String>(TAB_KEY)?.let { name -> MonthTab.entries.firstOrNull { it.name == name } } ?: MonthTab.WEEK,
        ),
    )
    private var noticeId = 0L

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

    /** Hoja del día: abrir, marcar y «Lo mejor del día» (D-040). */
    internal val day = MonthDayActions(
        scope = viewModelScope,
        logs = logs,
        dayNotes = dayNotes,
        journal = journal,
        transient = transient,
        state = { state.value },
        notice = ::notice,
    )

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

    fun selectTab(tab: MonthTab) {
        savedState[TAB_KEY] = tab.name
        transient.update { it.copy(tab = tab) }
    }

    /** Semana anterior en SEMANA; no antes de la primera semana con la app. */
    fun previousWeek() {
        val week = state.value.week
        val monday = week.monday ?: return
        if (week.canGoPrevious) transient.update { it.copy(week = previousWeek(monday), selectedDay = null) }
    }

    /** Semana siguiente en SEMANA; no pasa de la actual. */
    fun nextWeek() {
        val week = state.value.week
        val monday = week.monday ?: return
        if (week.canGoNext) transient.update { it.copy(week = monday.plus(7, DateTimeUnit.DAY), selectedDay = null) }
    }

    /** HÁBITOS en CUADRÍCULA o en TARJETAS; se guarda en DataStore (la última elegida). */
    fun setHabitsGrid(grid: Boolean) {
        if (state.value.habitsGrid == grid) return
        write {
            settings.setHabitsGrid(grid)
            true
        }
    }

    fun previousMonth() = moveMonth(-1)

    fun nextMonth() {
        if (state.value.canGoNext) moveMonth(1)
    }

    private fun moveMonth(delta: Int) {
        val current = state.value.month ?: dates.today.value.yearMonth
        val target = if (delta > 0) current.plusMonth() else current.minusMonth()
        transient.update {
            it.copy(shown = target, selectedDay = null, selectedHabit = null, confirmArchive = false, editingMantra = false)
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

    /** `AVISO` o `ALARMA` en la hoja del hábito (D-042): vale desde ya, sin tocar la historia. */
    fun setAlarmFromSheet(alarm: Boolean) {
        val sheet = state.value.habitSheet?.takeIf { it.canEdit && it.alarm != alarm } ?: return
        write { habits.setAlarm(sheet.id, alarm) == HabitWriteResult.Ok }
    }

    // ---- Mantra, objetivos y lo mejor del día ----

    /**
     * Guarda el mantra de [month] al salir del campo: solo el mes en curso (`isMonthPlanEditable`).
     * El mes viaja con el texto: si se cambia de mes con el campo abierto, se guarda en el suyo.
     */
    fun saveMantra(month: YearMonth, text: String) {
        transient.update { it.copy(editingMantra = false) }
        if (!isMonthPlanEditable(month, dates.currentDate())) return
        val value = normalizeLine(mantraInput(text))
        val s = state.value
        if (s.month == month && value == s.mantra) return
        write { monthPlans.setMantra(month, value) == MonthPlanResult.Ok }
    }

    // ---- Protagonista (D-039) ----

    /**
     * `MARCAR COMO PROTAGONISTA` en la hoja del hábito: lo elige para el mes en curso, o lo quita si ya
     * lo era. No da horas ni toca la racha; el repositorio revalida (`canLead`).
     */
    fun toggleLeadFromSheet() {
        val sheet = state.value.habitSheet?.takeIf { it.canLead } ?: return
        // Solo el mes que muestra la hoja, y solo si sigue siendo el mes en curso (pasada la medianoche, no).
        val month = sheet.month?.takeIf { it == dates.currentDate().yearMonth } ?: return
        write { monthPlans.setLead(month, if (sheet.lead) null else sheet.id) == MonthPlanResult.Ok }
    }

    /** `EDITAR ›` del plan del mes: abre el mantra para escribir (solo el mes en curso). */
    fun editMantra() {
        if (state.value.mantraEditable) transient.update { it.copy(editingMantra = true) }
    }

    /** Marca o desmarca el objetivo [slot]. No da horas ni toca la racha. Solo el mes en curso. */
    fun toggleGoal(slot: Int) {
        val s = state.value
        val month = s.month ?: return
        val goal = s.goals.firstOrNull { it.slot == slot } ?: return
        if (!s.goalsEditable) return
        write { monthPlans.setGoalDone(month, slot, !goal.done) == MonthPlanResult.Ok }
    }

    // ---- Hábitos del mes ----

    /**
     * Reordena las tarjetas de un grupo ([groupIds], en su orden nuevo). Se guarda el orden completo:
     * los del grupo ocupan las mismas posiciones que tenían y los demás no se mueven, así Hoy (que no
     * agrupa por tipo) solo cambia lo que el usuario movió.
     */
    fun reorderGroup(groupIds: List<String>) {
        val order = state.value.activeOrder
        val members = groupIds.toSet()
        if (!order.containsAll(members)) return
        val moved = groupIds.iterator()
        val full = order.map { if (it in members) moved.next() else it }
        if (full != order) reorder(full)
    }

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

internal const val SAVE_FAILED = "No se pudo guardar."

/** Clave de la pestaña en el `SavedStateHandle`. */
private const val TAB_KEY = "month_tab"
