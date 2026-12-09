package com.isiteki.app.feature.onboarding

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.OnboardingStep
import com.isiteki.app.domain.rules.hardModeExample
import com.isiteki.app.ui.components.EditorUi
import com.isiteki.app.ui.formatTime
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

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
    /** No se pudo leer el borrador guardado: la pantalla ofrece reintentar ([OnboardingViewModel.retryLoad]). */
    val loadError: String? = null,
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
    /** `4 hábitos · 1 h 34 min de media al día`, o el aviso de menos de 3 o más de 6. */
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
