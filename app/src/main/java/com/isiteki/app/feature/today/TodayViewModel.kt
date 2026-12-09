package com.isiteki.app.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.FocusNotifier
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.PlanResult
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.repository.SoundPlayer
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.planWithMinutes
import com.isiteki.app.domain.rules.planWithTime
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.ui.components.EditorUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Pantalla Hoy: racha, hábitos del día en orden de agenda, «Solo hoy» y horas en vivo. */
class TodayViewModel(
    private val journal: JournalRepository,
    private val logs: HabitLogRepository,
    private val habits: HabitRepository,
    private val plans: DayPlanRepository,
    private val settings: SettingsRepository,
    sounds: SoundPlayer,
    dates: DateProvider,
    focus: FocusRepository,
    notifier: FocusNotifier,
) : ViewModel() {

    private val transient = MutableStateFlow(Transient())
    private var latestSettings = LocalSettings()
    private val celebrator = TodayCelebrator(journal, settings, sounds, transient) { latestSettings }
    private val focusStarter = TodayFocusStarter(journal, plans, focus, notifier, dates)

    /** Hábitos vistos en el último estado (para abrir la hoja de edición). */
    private var latestHabits: List<HabitWithSchedules> = emptyList()

    /** Planes vistos en el último estado (para cambiar «solo hoy» a partir del plan actual). */
    private var latestPlans: List<DayPlan> = emptyList()

    val state: StateFlow<TodayUiState> = combine(
        journal.observe(),
        settings.observe(),
        plans.observePlans(),
        dates.timeOfDay,
        combine(transient, focusSnapshots(focus, dates), ::Pair),
    ) { j, prefs, dayPlans, now, (t, f) ->
        latestSettings = prefs
        latestHabits = j.habits
        latestPlans = dayPlans
        todayUiState(TodaySources(j, prefs, dayPlans, now, f), t)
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
                    result == LogResult.Ok && done -> celebrator.celebrate(habitId, date, fromYesterdayTab)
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

    fun onDayCountsShown() {
        transient.value = transient.value.copy(dayCounts = false)
    }

    fun onCelebrationNoticeShown(id: Long) {
        if (transient.value.celebrationNotice?.id == id) transient.value = transient.value.copy(celebrationNotice = null)
    }

    // ---- Hojas ----

    fun openStreakHelp() {
        transient.value = transient.value.copy(streakHelpOpen = true)
    }

    fun closeStreakHelp() {
        transient.value = transient.value.copy(streakHelpOpen = false)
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
        // Hoy solo edita («Editar hábito ›» de «Solo hoy»): los hábitos se crean en Mes (D-031).
        val habitId = editor.habitId ?: return
        if (!editor.canSave) return
        // En curso desde ya: un segundo toque en GUARDAR no guarda dos veces.
        transient.value = transient.value.copy(editor = editor.copy(saving = true))
        viewModelScope.launch {
            val result = try {
                habits.update(habitId, editor.draft)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (result == HabitWriteResult.Ok) {
                transient.value = transient.value.copy(editor = null)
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
            transient.value = transient.value.copy(editor = null)
        }
    }

    // ---- «Solo hoy» y quitados de hoy (D-028) ----

    /** Toque en el nombre de un hábito de HOY: abre su hoja «Solo hoy». */
    fun openSolo(habitId: String) {
        transient.value = transient.value.copy(soloHabitId = habitId)
    }

    fun closeSolo() {
        transient.value = transient.value.copy(soloHabitId = null)
    }

    /** `Editar hábito ›`: cierra «Solo hoy» y abre la hoja de siempre (cambia todos los días). */
    fun editFromSolo() {
        val habitId = transient.value.soloHabitId ?: return
        closeSolo()
        openEditHabit(habitId)
    }

    fun setSoloTime(time: LocalTime?) = changeSolo { plan, habit -> planWithTime(plan, habit, time) }

    fun setSoloMinutes(minutes: Int) = changeSolo { plan, habit -> planWithMinutes(plan, habit, minutes) }

    fun toggleSoloSkip() = changeSolo { plan, _ -> plan.copy(skipped = !plan.skipped) }

    fun toggleSkippedList() {
        transient.value = transient.value.copy(skippedOpen = !transient.value.skippedOpen)
    }

    /** `Volver a hoy` en la lista de quitados. */
    fun restore(habitId: String) = changePlan(habitId) { plan, _ -> plan.copy(skipped = false) }

    private fun changeSolo(change: (DayPlan, Habit) -> DayPlan) {
        transient.value.soloHabitId?.let { changePlan(it, change) }
    }

    /**
     * Guarda al momento el plan de hoy de [habitId] (sin botón GUARDAR). El repositorio lo revalida
     * con el hoy vigente (`checkPlan`). Los avisos se reprogramarán a partir de los planes guardados.
     */
    private fun changePlan(habitId: String, change: (DayPlan, Habit) -> DayPlan) {
        val today = state.value.date ?: return
        val habit = latestHabits.firstOrNull { it.habit.id == habitId }?.habit ?: return
        val current = latestPlans.firstOrNull { it.habitId == habitId && it.localDate == today } ?: DayPlan(habitId, today)
        viewModelScope.launch {
            try {
                if (plans.save(change(current, habit)) != PlanResult.Ok) notice("No se pudo cambiar hoy.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice("No se pudo guardar. Vuelve a tocar.")
            }
        }
    }

    // ---- Enfoque (D-032) ----

    private var startingFocus = false

    /** Botón de enfoque de «Solo hoy»: empieza la sesión o abre la que ya corre. */
    fun startFocus() {
        val habitId = transient.value.soloHabitId ?: return
        if (startingFocus) return
        startingFocus = true
        viewModelScope.launch {
            try {
                when (val result = focusStarter.start(habitId)) {
                    FocusStart.Open -> transient.value = transient.value.copy(soloHabitId = null, openFocus = true)
                    is FocusStart.Notice -> notice(result.text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice("No se pudo empezar. Vuelve a tocar.")
            } finally {
                startingFocus = false
            }
        }
    }

    /** La pantalla ya abrió el enfoque (efecto de un solo uso). */
    fun onFocusOpened() {
        transient.value = transient.value.copy(openFocus = false)
    }

    /** `HECHO` en el enfoque ya registró [habitId] en [date]: se celebra como un toque en la fila. */
    fun onFocusLogged(habitId: String, date: LocalDate) {
        viewModelScope.launch { celebrator.celebrate(habitId, date, fromYesterdayTab = false) }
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
