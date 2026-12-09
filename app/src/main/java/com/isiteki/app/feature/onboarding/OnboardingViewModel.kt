package com.isiteki.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.rules.CustomHabitInput
import com.isiteki.app.domain.rules.HabitTemplates
import com.isiteki.app.domain.rules.ONBOARDING_MAX_HABITS
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.PROFILE_NAME_MAX
import com.isiteki.app.domain.rules.canAddTemplate
import com.isiteki.app.domain.rules.habitTitleInput
import com.isiteki.app.domain.rules.validateOnboarding
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.label
import com.isiteki.app.ui.twoDigits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number

data class TemplateItem(
    val key: String,
    val title: String,
    val areaLabel: String,
    val type: HabitType,
    val selected: Boolean,
    val enabled: Boolean,
)

data class OnboardingUiState(
    val name: String = "",
    val reviewTime: LocalTime = LocalTime(7, 30),
    /** Opcional: sin ella, Hoy muestra solo la fecha, sin la semana de vida. */
    val birthDate: LocalDate? = null,
    val habitTitle: String = "",
    val habitArea: Area = Area.MIND,
    val habitType: HabitType = HabitType.NON_NEGOTIABLE,
    val templates: List<TemplateItem> = emptyList(),
    val canStart: Boolean = false,
    val error: String? = null,
    val saving: Boolean = false,
    val finished: Boolean = false,
) {
    val reviewTimeLabel: String get() = formatTime(reviewTime)

    /** `15/06/1995`, o `null` si no se ha elegido. */
    val birthDateLabel: String? get() = birthDate?.let { "${twoDigits(it.day)}/${twoDigits(it.month.number)}/${it.year}" }
}

/** Onboarding de 1 pantalla (< 30 s, D-006). */
class OnboardingViewModel(private val profiles: ProfileRepository) : ViewModel() {

    private val selected = MutableStateFlow<Set<String>>(emptySet())
    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    init {
        recompute()
    }

    fun setName(value: String) = edit { it.copy(name = value.take(PROFILE_NAME_MAX)) }

    /** Fecha de nacimiento elegida, o `null` para quitarla. */
    fun setBirthDate(value: LocalDate?) = edit { it.copy(birthDate = value) }

    fun setHabitTitle(value: String) = edit { it.copy(habitTitle = habitTitleInput(value)) }

    fun setArea(area: Area) = edit { it.copy(habitArea = area) }

    fun setType(type: HabitType) = edit { it.copy(habitType = type) }

    /** Mueve la hora de la revisión en pasos de 30 min, dentro del día. */
    fun shiftReviewTime(steps: Int) = edit {
        val minutes = (it.reviewTime.hour * 60 + it.reviewTime.minute + steps * 30).mod(24 * 60)
        it.copy(reviewTime = LocalTime(minutes / 60, minutes % 60))
    }

    fun toggleTemplate(key: String) {
        selected.update { if (key in it) it - key else it + key }
        recompute()
    }

    fun start() {
        val s = _state.value
        if (s.saving || s.finished) return
        val input = input(s)
        val errors = validateOnboarding(input)
        if (errors.isNotEmpty()) {
            _state.update { it.copy(error = messageFor(errors)) }
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = try {
                profiles.completeOnboarding(input)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La transacción se deshizo entera: se puede reintentar sin duplicar nada.
                _state.update { it.copy(saving = false, error = "// NO SE PUDO GUARDAR. NO SE CAMBIÓ NADA. REINTENTA.") }
                return@launch
            }
            when (result) {
                is SetupResult.Ok, SetupResult.AlreadySetUp -> _state.update { it.copy(saving = false, finished = true) }
                is SetupResult.Invalid -> _state.update { it.copy(saving = false, error = messageFor(result.errors)) }
            }
        }
    }

    private fun edit(change: (OnboardingUiState) -> OnboardingUiState) {
        _state.update(change)
        recompute()
    }

    private fun input(s: OnboardingUiState) = OnboardingInput(
        name = s.name,
        reviewTime = s.reviewTime,
        mainHabit = CustomHabitInput(s.habitTitle, s.habitArea, s.habitType),
        templateKeys = selected.value,
        birthDate = s.birthDate,
    )

    private fun recompute() {
        val chosen = selected.value
        val roomLeft = canAddTemplate(chosen.size)
        _state.update { s ->
            s.copy(
                templates = HabitTemplates.map { t ->
                    TemplateItem(
                        key = t.key,
                        title = t.title,
                        areaLabel = t.area.label(),
                        type = t.type,
                        selected = t.key in chosen,
                        enabled = t.key in chosen || roomLeft,
                    )
                },
                canStart = validateOnboarding(input(s)).isEmpty(),
                error = null,
            )
        }
    }

    private fun messageFor(errors: Set<OnboardingError>): String = when {
        OnboardingError.NAME_EMPTY in errors -> "// FALTA TU NOMBRE"
        OnboardingError.HABIT_EMPTY in errors -> "// ESCRIBE TU HÁBITO PRINCIPAL"
        OnboardingError.DUPLICATE_TITLE in errors -> "// HÁBITO REPETIDO"
        OnboardingError.TOO_MANY_HABITS in errors -> "// MÁXIMO $ONBOARDING_MAX_HABITS HÁBITOS"
        OnboardingError.BIRTH_DATE_INVALID in errors -> "// FECHA DE NACIMIENTO NO VÁLIDA"
        else -> "// REVISA LOS DATOS"
    }
}
