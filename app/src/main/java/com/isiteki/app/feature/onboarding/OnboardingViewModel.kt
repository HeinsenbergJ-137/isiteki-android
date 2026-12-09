package com.isiteki.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.repository.OnboardingDraftStore
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.DraftEditor
import com.isiteki.app.domain.rules.DraftHabit
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.NEW_HABIT_DEFAULTS
import com.isiteki.app.domain.rules.ONBOARDING_STEPS
import com.isiteki.app.domain.rules.OnboardingDraft
import com.isiteki.app.domain.rules.OnboardingStep
import com.isiteki.app.domain.rules.decodeDraft
import com.isiteki.app.domain.rules.encodeDraft
import com.isiteki.app.domain.rules.finishOnboardingErrors
import com.isiteki.app.domain.rules.futureSelfInput
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.isValidGoalHours
import com.isiteki.app.domain.rules.isValidLifeHorizon
import com.isiteki.app.domain.rules.nextCustomHabitId
import com.isiteki.app.domain.rules.normalizeTitle
import com.isiteki.app.domain.rules.profileNameInput
import com.isiteki.app.domain.rules.toInput
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Onboarding de 7 pasos (Fase 4, D-025). Cada cambio se guarda como borrador (también la hoja de
 * hábito abierta): si se cierra la app a mitad, al volver sigue en el mismo paso. EMPEZAR guarda
 * perfil, hábitos y yo futuro en una transacción de Room y después, en una sola escritura de
 * DataStore, aplica los ajustes y borra el borrador. Si la app muere entre las dos, el arranque
 * termina la segunda (`RootViewModel`).
 */
class OnboardingViewModel(
    private val profiles: ProfileRepository,
    private val drafts: OnboardingDraftStore,
    private val dates: DateProvider,
) : ViewModel() {

    /** `null` mientras se lee el borrador guardado. */
    private val draft = MutableStateFlow<OnboardingDraft?>(null)
    private val transient = MutableStateFlow(Transient())
    private var saver: Job? = null

    val state: StateFlow<OnboardingUiState> = combine(draft, transient, dates.today) { d, t, today ->
        when {
            d != null -> render(d, t, today)
            t.loadFailed -> OnboardingUiState(loading = true, loadError = "No se pudo leer tu configuración guardada.")
            else -> OnboardingUiState(loading = true)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, OnboardingUiState())

    init {
        load()
    }

    /** Tras un fallo de lectura: vuelve a leer el borrador (nunca lo pisa con uno vacío). */
    fun retryLoad() {
        if (draft.value == null && transient.value.loadFailed) load()
    }

    private fun load() {
        transient.update { it.copy(loadFailed = false) }
        viewModelScope.launch {
            val text = try {
                drafts.loadDraft()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                transient.update { it.copy(loadFailed = true) }
                return@launch
            }
            val saved = decodeDraft(text)
            transient.update { it.copy(showBoot = saved == null) }
            draft.value = saved ?: OnboardingDraft()
            // Cada cambio posterior se guarda; el último manda si llegan varios seguidos.
            saver = launch { draft.filterNotNull().drop(1).collectLatest(::autosave) }
        }
    }

    private suspend fun autosave(d: OnboardingDraft) {
        val ok = try {
            drafts.saveDraft(encodeDraft(d))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        transient.update { it.copy(draftSaveFailed = !ok) }
    }

    fun onBootDone() = transient.update { it.copy(showBoot = false) }

    // ---- Paso 1 ----

    fun setName(value: String) = edit { it.copy(name = profileNameInput(value)) }

    fun setBirthDate(value: LocalDate) = edit { it.copy(birthDate = value) }

    fun setLifeHorizon(years: Int) {
        if (isValidLifeHorizon(years)) edit { it.copy(lifeHorizonYears = years) }
    }

    // ---- Paso 2 ----

    fun setPhrase(area: Area, value: String) = editFuture(area) { it.copy(phrase = futureSelfInput(value)) }

    fun setGoal(area: Area, hours: Int) {
        if (isValidGoalHours(hours)) editFuture(area) { it.copy(goalHours = hours) }
    }

    // ---- Paso 3 ----

    fun toggleHabit(id: String) = edit { d -> d.copy(habits = d.habits.map { if (it.id == id) it.copy(selected = !it.selected) else it }) }

    /** Tocar el nombre abre la misma hoja de editar hábito de Hoy (sin ARCHIVAR). */
    fun openHabit(id: String) {
        val habit = draft.value?.habits?.firstOrNull { it.id == id } ?: return
        edit { it.copy(editor = DraftEditor(id, habit.draft)) }
    }

    /** `+ Crear el mío`: la hoja vacía. */
    fun openNewHabit() = edit { it.copy(editor = DraftEditor(null, NEW_HABIT_DEFAULTS)) }

    fun updateEditor(value: HabitDraft) {
        val cleaned = value.copy(name = habitNameInput(value.name))
        edit { d -> d.editor?.let { d.copy(editor = it.copy(draft = cleaned)) } ?: d }
    }

    fun dismissEditor() = edit { it.copy(editor = null) }

    /** Guardar en la hoja deja el hábito marcado: si lo editas, lo quieres. */
    fun saveEditor() {
        val d = draft.value ?: return
        val editor = d.editor ?: return
        if (editorErrors(d, editor).isNotEmpty()) return
        val clean = editor.draft.copy(name = normalizeTitle(editor.draft.name))
        edit {
            val id = editor.habitId
            val habits = if (id == null) {
                it.habits + DraftHabit(nextCustomHabitId(it.habits), clean, templateKey = null, selected = true)
            } else {
                it.habits.map { h -> if (h.id == id) h.copy(draft = clean, selected = true) else h }
            }
            it.copy(habits = habits, editor = null)
        }
    }

    // ---- Pasos 4 y 5 ----

    fun setReviewTime(time: LocalTime) = edit { it.copy(reviewTime = time) }

    fun setEveningTime(time: LocalTime) = edit { it.copy(eveningTime = time) }

    /** Lo dice la pantalla (permiso de Android): solo cambia el texto de los pasos 4 y 7. */
    fun setNotificationsGranted(granted: Boolean) = transient.update { it.copy(notificationsGranted = granted) }

    fun setHardMode(enabled: Boolean) = edit { it.copy(hardMode = enabled) }

    // ---- Navegación ----

    /** SIGUIENTE (también VINCULAR MÁS TARDE en el paso 6 y EMPEZAR en el 7). */
    fun next() {
        val s = current() ?: return
        if (!s.canNext) return
        if (s.step == OnboardingStep.SUMMARY) {
            start()
            return
        }
        transient.update { it.copy(forward = true) }
        edit { d ->
            if (d.returnToSummary) {
                d.copy(step = OnboardingStep.SUMMARY, returnToSummary = false)
            } else {
                d.copy(step = (d.step + 1).coerceAtMost(ONBOARDING_STEPS))
            }
        }
    }

    /** `Saltar`: solo en el paso 2, que se puede dejar vacío entero. */
    fun skip() {
        if (current()?.canSkip == true) next()
    }

    /**
     * Flecha atrás y botón atrás del sistema: vuelve al paso anterior sin perder lo escrito (al
     * resumen si se llegó desde «editar»). `false` en el paso 1, para que el sistema salga.
     */
    fun back(): Boolean {
        val d = draft.value ?: return false
        if (d.step == OnboardingStep.IDENTITY) return false
        transient.update { it.copy(forward = false) }
        edit {
            if (it.returnToSummary) {
                it.copy(step = OnboardingStep.SUMMARY, returnToSummary = false, editor = null)
            } else {
                it.copy(step = it.step - 1, editor = null)
            }
        }
        return true
    }

    /** `editar` en un bloque del resumen: salta a su paso; SIGUIENTE vuelve aquí. */
    fun editStep(step: Int) {
        if (step !in OnboardingStep.IDENTITY until OnboardingStep.SUMMARY) return
        transient.update { it.copy(forward = false) }
        edit { it.copy(step = step, returnToSummary = true) }
    }

    /** EMPEZAR: guarda perfil, hábitos, yo futuro y ajustes; fecha de inicio = hoy. */
    private fun start() {
        val d = draft.value ?: return
        val t = transient.value
        if (t.saving || t.finished) return
        val input = d.toInput()
        val errors = finishOnboardingErrors(input, dates.today.value)
        if (errors.isNotEmpty()) {
            transient.update { it.copy(error = messageFor(errors)) }
            return
        }
        transient.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            // 1) Room, en una transacción: si falla no se escribió nada (ni Room ni ajustes).
            val result = try {
                profiles.completeOnboarding(input)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                transient.update { it.copy(saving = false, error = "No se pudo guardar. No se cambió nada. Reinténtalo.") }
                return@launch
            }
            when (result) {
                is SetupResult.Ok, SetupResult.AlreadySetUp -> {
                    // 2) DataStore, en una sola escritura: ajustes y borrado del borrador. Si falla o
                    // la app muere antes, el perfil ya existe y el arranque lo termina (RootViewModel).
                    saver?.cancel()
                    try {
                        drafts.finishOnboarding(d.hardMode, d.eveningTime)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Se reintenta en el próximo arranque.
                    }
                    transient.update { it.copy(saving = false, finished = true) }
                }
                is SetupResult.Invalid -> transient.update { it.copy(saving = false, error = messageFor(result.errors)) }
            }
        }
    }

    /** Estado calculado al momento, sin esperar a que [state] lo publique. */
    private fun current(): OnboardingUiState? = draft.value?.let { render(it, transient.value, dates.today.value) }

    private fun edit(change: (OnboardingDraft) -> OnboardingDraft) {
        transient.update { it.copy(error = null) }
        draft.update { current -> current?.let(change) }
    }

    private fun editFuture(area: Area, change: (FutureSelf) -> FutureSelf) =
        edit { d -> d.copy(futureSelf = d.futureSelf.map { if (it.area == area) change(it) else it }) }
}
