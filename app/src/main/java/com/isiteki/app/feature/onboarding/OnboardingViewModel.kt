package com.isiteki.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.OnboardingDraftStore
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.DraftHabit
import com.isiteki.app.domain.rules.HabitCount
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.NEW_HABIT_DEFAULTS
import com.isiteki.app.domain.rules.ONBOARDING_STEPS
import com.isiteki.app.domain.rules.OnboardingDraft
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingStep
import com.isiteki.app.domain.rules.canLeaveIdentity
import com.isiteki.app.domain.rules.decodeDraft
import com.isiteki.app.domain.rules.encodeDraft
import com.isiteki.app.domain.rules.futureSelfInput
import com.isiteki.app.domain.rules.habitCount
import com.isiteki.app.domain.rules.habitCounterText
import com.isiteki.app.domain.rules.habitDetailText
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.habitsAndMinutes
import com.isiteki.app.domain.rules.hardModeExample
import com.isiteki.app.domain.rules.isValidBirthDate
import com.isiteki.app.domain.rules.isValidGoalHours
import com.isiteki.app.domain.rules.isValidLifeHorizon
import com.isiteki.app.domain.rules.lifeWeekText
import com.isiteki.app.domain.rules.nextCustomHabitId
import com.isiteki.app.domain.rules.normalizeTitle
import com.isiteki.app.domain.rules.profileNameInput
import com.isiteki.app.domain.rules.toInput
import com.isiteki.app.domain.rules.totalLifeWeeks
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.domain.rules.weekOfLife
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.ui.components.EditorUi
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.twoDigits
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
import kotlinx.datetime.number

/** Fila del paso 3: `Planificar el día` · `Mente · 10 min · todos los días`. */
data class DraftHabitUi(
    val id: String,
    val title: String,
    val detail: String,
    val type: HabitType,
    val selected: Boolean,
)

/** Campo del paso 2 para un área. */
data class FutureSelfUi(
    val area: Area,
    val phrase: String,
    val placeholder: String,
    val goalHours: Int,
)

/** Bloque del resumen (paso 7); `editar` salta a [step]. */
data class SummaryBlock(val step: Int, val text: String)

data class OnboardingUiState(
    val loading: Boolean = true,
    /** Arranque del sistema antes del paso 1: solo la primera vez, sin borrador guardado. */
    val showBoot: Boolean = false,
    val step: Int = OnboardingStep.IDENTITY,
    /** Sentido del último cambio de paso, para el deslizamiento. */
    val forward: Boolean = true,
    val today: LocalDate = LocalDate(2000, 1, 1),
    val name: String = "",
    val birthDate: LocalDate? = null,
    /** `01/01/2000`. */
    val birthLabel: String? = null,
    /** Semana de vida con la fecha ya válida; `null` antes. */
    val lifeWeek: Int? = null,
    val totalWeeks: Int = 0,
    val horizonYears: Int = 0,
    val futureSelf: List<FutureSelfUi> = emptyList(),
    val habits: List<DraftHabitUi> = emptyList(),
    /** `4 hábitos · 2 h 25 min al día`, o el aviso de menos de 3 o más de 6. */
    val habitCounter: String = "",
    val reviewTime: LocalTime = LocalTime(8, 0),
    val eveningTime: LocalTime = LocalTime(21, 0),
    val notificationsGranted: Boolean = false,
    val hardMode: Boolean = true,
    val hardModeExample: String = "",
    val summary: List<SummaryBlock> = emptyList(),
    val canNext: Boolean = false,
    val canSkip: Boolean = false,
    /** `SIGUIENTE`, `VINCULAR MÁS TARDE` (paso 6) o `EMPEZAR` (paso 7). */
    val primaryLabel: String = "SIGUIENTE",
    val editor: EditorUi? = null,
    val saving: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null,
) {
    val reviewTimeLabel: String get() = formatTime(reviewTime)
    val eveningTimeLabel: String get() = formatTime(eveningTime)
}

private data class Transient(
    val showBoot: Boolean = false,
    val forward: Boolean = true,
    val notificationsGranted: Boolean = false,
    val editor: EditorUi? = null,
    val saving: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null,
)

private val Placeholders = mapOf(
    Area.MIND to "Duermo 7 h y leo 20 libros al año",
    Area.BODY to "75 kg, corro 10 km sin parar",
    Area.CAREER to "Vivo de mi propio proyecto",
    Area.FAMILY to "Ceno sin móvil con los míos cada semana",
)

/**
 * Onboarding de 7 pasos (Fase 4, D-025). Cada cambio se guarda como borrador: si se cierra la app a
 * mitad, al volver sigue en el mismo paso. EMPEZAR guarda todo de una vez y borra el borrador.
 */
class OnboardingViewModel(
    private val profiles: ProfileRepository,
    private val settings: SettingsRepository,
    private val drafts: OnboardingDraftStore,
    private val dates: DateProvider,
) : ViewModel() {

    /** `null` mientras se lee el borrador guardado. */
    private val draft = MutableStateFlow<OnboardingDraft?>(null)
    private val transient = MutableStateFlow(Transient())
    private var saver: Job? = null

    val state: StateFlow<OnboardingUiState> = combine(draft, transient, dates.today) { d, t, today ->
        if (d == null) OnboardingUiState(loading = true) else render(d, t, today)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, OnboardingUiState())

    init {
        viewModelScope.launch {
            val saved = decodeDraft(drafts.loadDraft())
            transient.update { it.copy(showBoot = saved == null) }
            draft.value = saved ?: OnboardingDraft()
            // Cada cambio posterior se guarda; el último manda si llegan varios seguidos.
            saver = launch { draft.filterNotNull().drop(1).collectLatest { drafts.saveDraft(encodeDraft(it)) } }
        }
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
        transient.update { it.copy(editor = EditorUi(id, habit.draft, validateHabitDraft(habit.draft), canArchive = false)) }
    }

    /** `+ Crear el mío`: la hoja vacía. */
    fun openNewHabit() = transient.update { it.copy(editor = EditorUi(null, NEW_HABIT_DEFAULTS, validateHabitDraft(NEW_HABIT_DEFAULTS))) }

    fun updateEditor(value: HabitDraft) {
        val editor = transient.value.editor ?: return
        val cleaned = value.copy(name = habitNameInput(value.name))
        transient.update { it.copy(editor = editor.copy(draft = cleaned, errors = validateHabitDraft(cleaned))) }
    }

    fun dismissEditor() = transient.update { it.copy(editor = null) }

    /** Guardar en la hoja deja el hábito marcado: si lo editas, lo quieres. */
    fun saveEditor() {
        val editor = transient.value.editor ?: return
        if (!editor.canSave) return
        val clean = editor.draft.copy(name = normalizeTitle(editor.draft.name))
        edit { d ->
            val id = editor.habitId
            if (id == null) {
                d.copy(habits = d.habits + DraftHabit(nextCustomHabitId(d.habits), clean, templateKey = null, selected = true))
            } else {
                d.copy(habits = d.habits.map { if (it.id == id) it.copy(draft = clean, selected = true) else it })
            }
        }
        transient.update { it.copy(editor = null) }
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
        transient.update { it.copy(forward = false, editor = null) }
        edit {
            if (it.returnToSummary) {
                it.copy(step = OnboardingStep.SUMMARY, returnToSummary = false)
            } else {
                it.copy(step = it.step - 1)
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
        transient.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = try {
                settings.setHardMode(d.hardMode)
                settings.setEveningTime(d.eveningTime)
                profiles.completeOnboarding(d.toInput())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La transacción se deshizo entera: se puede reintentar sin duplicar nada.
                transient.update { it.copy(saving = false, error = "No se pudo guardar. No se cambió nada. Reinténtalo.") }
                return@launch
            }
            when (result) {
                is SetupResult.Ok, SetupResult.AlreadySetUp -> {
                    saver?.cancel()
                    drafts.clearDraft()
                    transient.update { it.copy(saving = false, finished = true) }
                }
                is SetupResult.Invalid -> transient.update { it.copy(saving = false, error = messageFor(result.errors)) }
            }
        }
    }

    /** Estado calculado al momento, sin esperar a que [state] lo publique. */
    private fun current(): OnboardingUiState? = draft.value?.let { render(it, transient.value, dates.today.value) }

    private fun edit(change: (OnboardingDraft) -> OnboardingDraft) {
        draft.update { current -> current?.let(change) }
        transient.update { it.copy(error = null) }
    }

    private fun editFuture(area: Area, change: (FutureSelf) -> FutureSelf) =
        edit { d -> d.copy(futureSelf = d.futureSelf.map { if (it.area == area) change(it) else it }) }

    private fun render(d: OnboardingDraft, t: Transient, today: LocalDate): OnboardingUiState {
        val birth = d.birthDate?.takeIf { isValidBirthDate(it, today) }
        val total = totalLifeWeeks(d.lifeHorizonYears)
        val lifeWeek = birth?.let { weekOfLife(it, today) }
        val selected = d.selectedHabits.map { it.draft }
        val canNext = when (d.step) {
            OnboardingStep.IDENTITY -> canLeaveIdentity(d.name, d.birthDate, today)
            OnboardingStep.HABITS -> habitCount(selected.size) != HabitCount.TOO_FEW
            OnboardingStep.SUMMARY -> !t.saving && selected.isNotEmpty()
            else -> true
        }
        return OnboardingUiState(
            loading = false,
            showBoot = t.showBoot,
            step = d.step,
            forward = t.forward,
            today = today,
            name = d.name,
            birthDate = d.birthDate,
            birthLabel = d.birthDate?.let(::dateLabel),
            lifeWeek = lifeWeek,
            totalWeeks = total,
            horizonYears = d.lifeHorizonYears,
            futureSelf = d.futureSelf.map { FutureSelfUi(it.area, it.phrase, Placeholders.getValue(it.area), it.goalHours) },
            habits = d.habits.map { DraftHabitUi(it.id, it.draft.name, habitDetailText(it.draft), it.draft.type, it.selected) },
            habitCounter = habitCounterText(selected),
            reviewTime = d.reviewTime,
            eveningTime = d.eveningTime,
            notificationsGranted = t.notificationsGranted,
            hardMode = d.hardMode,
            hardModeExample = hardModeExample(d.hardMode, lifeWeek, total, selected.size),
            summary = summary(d, lifeWeek, total, selected, t.notificationsGranted),
            canNext = canNext && !t.saving,
            canSkip = d.step == OnboardingStep.FUTURE_SELF,
            primaryLabel = when (d.step) {
                OnboardingStep.PARTNER -> "VINCULAR MÁS TARDE"
                OnboardingStep.SUMMARY -> "EMPEZAR"
                else -> "SIGUIENTE"
            },
            editor = t.editor,
            saving = t.saving,
            finished = t.finished,
            error = t.error,
        )
    }

    private fun summary(
        d: OnboardingDraft,
        lifeWeek: Int?,
        total: Int,
        selected: List<HabitDraft>,
        notifications: Boolean,
    ): List<SummaryBlock> = listOf(
        SummaryBlock(
            OnboardingStep.IDENTITY,
            listOfNotNull(
                d.name.trim(),
                d.birthDate?.let { "nacido el ${dateLabel(it)}" },
                lifeWeek?.let { lifeWeekText(it, total).replaceFirstChar(Char::lowercase) },
            ).joinToString(" · "),
        ),
        SummaryBlock(OnboardingStep.FUTURE_SELF, "Yo futuro: ${d.futureSelf.count { it.phrase.isNotBlank() }} de 4 áreas definidas"),
        SummaryBlock(OnboardingStep.HABITS, "${habitsAndMinutes(selected)} al día"),
        SummaryBlock(
            OnboardingStep.SCHEDULE,
            "Mañana ${formatTime(d.reviewTime)} · Noche ${formatTime(d.eveningTime)} · " +
                if (notifications) "avisos activados" else "avisos desactivados",
        ),
        SummaryBlock(OnboardingStep.HARD_MODE, "Modo duro: ${if (d.hardMode) "activado" else "desactivado"}"),
        SummaryBlock(OnboardingStep.PARTNER, "Compañero: pendiente"),
    )

    private fun messageFor(errors: Set<OnboardingError>): String = when {
        OnboardingError.NAME_EMPTY in errors -> "Falta tu nombre."
        OnboardingError.NO_HABITS in errors -> "Elige al menos 3."
        OnboardingError.BIRTH_DATE_INVALID in errors -> "Revisa tu fecha de nacimiento."
        else -> "Revisa los datos."
    }
}

/** `01/01/2000`. */
private fun dateLabel(date: LocalDate): String = "${twoDigits(date.day)}/${twoDigits(date.month.number)}/${date.year}"
