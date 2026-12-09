package com.isiteki.app.feature.prepare

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.MonthPlanRepository
import com.isiteki.app.domain.repository.MonthPlanResult
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.MonthPrepError
import com.isiteki.app.domain.rules.NEW_HABIT_DEFAULTS
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.mantraInput
import com.isiteki.app.domain.rules.mantraSuggestion
import com.isiteki.app.domain.rules.monthGoalInput
import com.isiteki.app.domain.rules.monthPrepDraft
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.navigation.Routes
import com.isiteki.app.ui.components.EditorUi
import com.isiteki.app.ui.monthName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth

/**
 * «Prepara el mes» (D-031): mantra, tres objetivos y los hábitos del mes en una pantalla. Se abre
 * con lo ya preparado (`monthPrepDraft`) y nada se escribe hasta `LISTO`, que lo guarda todo en una
 * transacción (`MonthPlanRepository.prepare`). Atrás no guarda nada. El mes viaja en la ruta
 * ([Routes.PREPARE_MONTH_ARG]).
 */
class PrepareViewModel(
    savedState: SavedStateHandle,
    private val monthPlans: MonthPlanRepository,
) : ViewModel() {

    private val month: YearMonth = YearMonth.parse(checkNotNull(savedState.get<String>(Routes.PREPARE_MONTH_ARG)))
    private val model = MutableStateFlow(PrepareModel(month))

    val state: StateFlow<PrepareUiState> = model.map(::prepareUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), prepareUiState(PrepareModel(month)))

    init {
        load()
    }

    /** Vuelve a abrir el formulario con lo guardado ahora (p. ej., tras un `STALE`). */
    fun reload() {
        model.update { it.copy(loading = true, stale = false, writeError = null, editor = null) }
        load()
    }

    // Foto fija a propósito: el formulario no cambia mientras se rellena (ARCHITECTURE §6.6). Se lee
    // en una transacción: hábitos, revisión y plan son de la misma versión.
    private fun load() {
        viewModelScope.launch {
            val snap = monthPlans.loadPrepSnapshot(month)
            val prep = monthPrepDraft(month, snap.habits, snap.plan, snap.today, snap.lastReviewed)
            val suggestion = mantraSuggestion(listOfNotNull(snap.currentPlan), snap.today)
            val form = prep?.let { PrepareForm(it, snap.habits, snap.today, snap.lastReviewed, suggestion) }
            model.update { it.copy(loading = false, form = form) }
        }
    }

    // ---- Mantra y objetivos ----

    fun setMantra(text: String) = edit { it.copy(mantra = mantraInput(text)) }

    fun setGoal(slot: Int, text: String) = edit { prep ->
        val goals = List(maxOf(prep.goals.size, slot + 1)) { prep.goals.getOrNull(it) }
        prep.copy(goals = goals.mapIndexed { i, g -> if (i == slot) monthGoalInput(text) else g })
    }

    // ---- Hábitos ----

    /** `SIGUE` ↔ `FUERA`. Un hábito nuevo con `FUERA` sale de la lista: aún no existe. */
    fun toggleKeep(key: String) = edit { prep ->
        val added = addedIndex(prep, key)
        if (added != null) {
            prep.copy(added = prep.added.filterIndexed { i, _ -> i != added })
        } else {
            prep.copy(habits = prep.habits.map { if (it.habitId == key) it.copy(keep = !it.keep) else it })
        }
    }

    fun openHabit(key: String) {
        val prep = model.value.form?.prep ?: return
        val draft = addedIndex(prep, key)?.let { prep.added[it] } ?: prep.habits.firstOrNull { it.habitId == key }?.draft ?: return
        model.update { it.copy(editor = EditorUi(key, draft, validateHabitDraft(draft), canArchive = false)) }
    }

    fun openNewHabit() {
        if (model.value.form == null) return
        model.update { it.copy(editor = EditorUi(null, NEW_HABIT_DEFAULTS, validateHabitDraft(NEW_HABIT_DEFAULTS), canArchive = false)) }
    }

    fun updateEditor(value: HabitDraft) {
        val cleaned = value.copy(name = habitNameInput(value.name))
        model.update { m -> m.copy(editor = m.editor?.copy(draft = cleaned, errors = validateHabitDraft(cleaned))) }
    }

    fun dismissEditor() = model.update { it.copy(editor = null) }

    /** Guarda la hoja en el formulario (no en la base: eso es `LISTO`). */
    fun saveEditor() {
        val editor = model.value.editor?.takeIf { it.canSave } ?: return
        val key = editor.habitId
        model.update { it.copy(editor = null) }
        edit { prep ->
            val added = key?.let { addedIndex(prep, it) }
            when {
                key == null -> prep.copy(added = prep.added + editor.draft)
                added != null -> prep.copy(added = prep.added.mapIndexed { i, d -> if (i == added) editor.draft else d })
                else -> prep.copy(habits = prep.habits.map { if (it.habitId == key) it.copy(draft = editor.draft) else it })
            }
        }
    }

    // ---- LISTO ----

    fun done() {
        val m = model.value
        val prep = m.form?.prep ?: return
        if (!prepareUiState(m).canFinish) return
        // En curso desde ya: un segundo toque no lanza otra escritura.
        model.update { it.copy(saving = true, writeError = null) }
        viewModelScope.launch {
            val outcome = try {
                monthPlans.prepare(prep)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            model.update { it.copy(saving = false) }
            when (outcome) {
                MonthPlanResult.Ok -> model.update { it.copy(finished = "${monthName(month.month)} preparado.") }
                is MonthPlanResult.Invalid -> model.update {
                    if (MonthPrepError.MONTH_NOT_PREPARABLE in outcome.errors) {
                        // Ya no toca preparar el mes: el formulario deja de estar disponible y la
                        // acción pasa a `VOLVER A MES`, como al abrirlo fuera de plazo (Codex, segunda pasada 4).
                        it.copy(form = null, editor = null, writeError = null)
                    } else {
                        val first = outcome.errors.minByOrNull { e -> e.ordinal }
                        it.copy(stale = MonthPrepError.STALE in outcome.errors, writeError = first?.let(::prepErrorText) ?: SAVE_FAILED)
                    }
                }
                else -> model.update { it.copy(writeError = SAVE_FAILED) }
            }
        }
    }

    // ---- Piezas ----

    /** Cambia el borrador; un cambio borra el error de la última escritura. */
    private fun edit(change: (MonthPrep) -> MonthPrep) = model.update { m ->
        val form = m.form ?: return@update m
        m.copy(form = form.copy(prep = change(form.prep)), writeError = if (m.stale) m.writeError else null)
    }

    private fun addedIndex(prep: MonthPrep, key: String): Int? = prep.added.indices.firstOrNull { addedKey(it) == key }
}
