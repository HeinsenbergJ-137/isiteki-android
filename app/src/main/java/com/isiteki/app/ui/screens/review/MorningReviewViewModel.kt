package com.isiteki.app.ui.screens.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.DateProvider
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.MorningReviewRepository
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.rules.MEMORABLE_MOMENT_MAX
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.normalizeSleepHours
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.scheduledOn
import com.isiteki.app.ui.formatDay
import com.isiteki.app.ui.formatSleep
import com.isiteki.app.ui.label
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

data class ReviewItem(
    val id: String,
    val title: String,
    val type: HabitType,
    val areaLabel: String,
    val done: Boolean,
)

enum class ReviewPhase {
    LOADING,
    EDITING,
    SAVING,

    /** Guardada en esta pantalla. */
    CONFIRMED,

    /** La ventana de 2 días se cerró con la pantalla abierta: no se guardó nada. */
    EXPIRED,
    ALREADY_DONE,
    NOT_APPLICABLE,
}

data class ReviewUiState(
    val phase: ReviewPhase = ReviewPhase.LOADING,
    val targetLabel: String = "",
    val items: List<ReviewItem> = emptyList(),
    val sleepHours: Float? = null,
    val sleepLabel: String = formatSleep(null),
    val moment: String = "",
    val error: String? = null,
) {
    val canConfirm: Boolean get() = phase == ReviewPhase.EDITING
}

/** Lo que el usuario está editando. Nada se escribe hasta confirmar. */
private data class Draft(
    val loaded: Boolean = false,
    val items: List<ReviewItem> = emptyList(),
    /** Lo que el usuario vio al abrir: base de las correcciones. */
    val initialDone: Set<String> = emptySet(),
    val done: Set<String> = emptySet(),
    val sleep: Float? = null,
    val moment: String = "",
)

/**
 * Revisión matutina de ayer en 1 pantalla (D-003, D-007). La fecha objetivo se fija al abrir y
 * viaja en la ruta ([TARGET_ARG]), así que sobrevive a la muerte del proceso; si la ventana se
 * cierra con la pantalla abierta (o al restaurarla otro día), pasa a [ReviewPhase.EXPIRED].
 */
class MorningReviewViewModel(
    savedState: SavedStateHandle,
    dates: DateProvider,
    profiles: ProfileRepository,
    habits: HabitRepository,
    logs: HabitLogRepository,
    private val reviews: MorningReviewRepository,
) : ViewModel() {

    /** Día revisado, fijado al abrir la pantalla. */
    val target: LocalDate = savedState.get<String>(TARGET_ARG)?.let(LocalDate::parse)
        ?: dates.currentDate().previousDay().also { savedState[TARGET_ARG] = it.toString() }

    private val draft = MutableStateFlow(Draft())
    private val outcome = MutableStateFlow<ReviewPhase?>(null)
    private val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            val allHabits = habits.observeHabits().first()
            val doneOnTarget = logs.observeLogs().first().filter { it.localDate == target }.map { it.habitId }.toSet()
            // Programados ese día + cualquiera con registro activo (aunque se archivara después):
            // un registro que cuenta XP nunca desaparece del editor.
            val scheduledIds = scheduledOn(allHabits, target).map { it.habit.id }.toSet()
            val shown = allHabits
                .filter { it.habit.id in scheduledIds || it.habit.id in doneOnTarget }
                .sortedWith(compareBy({ it.habit.sortOrder }, { it.habit.title }))
            val initial = doneOnTarget intersect shown.map { it.habit.id }.toSet()
            draft.value = Draft(
                loaded = true,
                items = shown.map {
                    ReviewItem(it.habit.id, it.habit.title, it.habit.type, it.habit.area.label(), done = false)
                },
                initialDone = initial,
                done = initial,
            )
        }
    }

    val state: StateFlow<ReviewUiState> = combine(
        dates.today,
        profiles.observeProfile(),
        reviews.observeReviews(),
        draft,
        combine(outcome, error) { o, e -> o to e },
    ) { today, profile, allReviews, d, (finalPhase, currentError) ->
        val availability = profile?.let {
            reviewAvailability(
                target = target,
                today = today,
                profileStart = it.startDate,
                alreadyReviewed = allReviews.any { r -> r.reviewedDate == target },
            )
        }
        val phase = finalPhase ?: when (availability) {
            ReviewAvailability.AVAILABLE -> if (d.loaded) ReviewPhase.EDITING else ReviewPhase.LOADING
            ReviewAvailability.EXPIRED -> ReviewPhase.EXPIRED
            ReviewAvailability.ALREADY_DONE -> ReviewPhase.ALREADY_DONE
            ReviewAvailability.NOT_APPLICABLE -> ReviewPhase.NOT_APPLICABLE
            null -> ReviewPhase.LOADING
        }
        ReviewUiState(
            phase = phase,
            targetLabel = formatDay(target),
            items = d.items.map { it.copy(done = it.id in d.done) },
            sleepHours = d.sleep,
            sleepLabel = formatSleep(d.sleep),
            moment = d.moment,
            error = currentError,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState(targetLabel = formatDay(target)))

    fun toggle(habitId: String) = editDraft { d ->
        d.copy(done = if (habitId in d.done) d.done - habitId else d.done + habitId)
    }

    /** Elige unas horas; tocar las mismas otra vez las borra (dato opcional). */
    fun setSleep(hours: Float) = editDraft { d -> d.copy(sleep = if (d.sleep == hours) null else normalizeSleepHours(hours)) }

    fun adjustSleep(delta: Float) = editDraft { d -> d.copy(sleep = normalizeSleepHours((d.sleep ?: DEFAULT_SLEEP) + delta)) }

    fun setMoment(text: String) = editDraft { d -> d.copy(moment = text.replace('\n', ' ').take(MEMORABLE_MOMENT_MAX)) }

    fun confirm() {
        // Guarda síncrona: `outcome` cambia antes de lanzar la corrutina, así un doble toque
        // no lanza dos confirmaciones aunque la UI aún no haya publicado SAVING.
        if (outcome.value != null || !state.value.canConfirm) return
        val d = draft.value
        outcome.value = ReviewPhase.SAVING
        error.value = null
        viewModelScope.launch {
            val result = try {
                reviews.confirm(ReviewDraft(target, d.initialDone, d.done, d.sleep, d.moment))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La transacción se deshizo entera: se puede reintentar sin duplicar nada.
                outcome.value = null
                error.value = "// NO SE PUDO GUARDAR. NO SE CAMBIÓ NADA. REINTENTA."
                return@launch
            }
            outcome.value = when (result) {
                ReviewResult.Ok -> ReviewPhase.CONFIRMED
                is ReviewResult.Rejected -> when (result.reason) {
                    ReviewAvailability.EXPIRED -> ReviewPhase.EXPIRED
                    ReviewAvailability.ALREADY_DONE -> ReviewPhase.ALREADY_DONE
                    ReviewAvailability.NOT_APPLICABLE, ReviewAvailability.AVAILABLE -> ReviewPhase.NOT_APPLICABLE
                }
                ReviewResult.NoProfile -> ReviewPhase.NOT_APPLICABLE
            }
        }
    }

    private fun editDraft(change: (Draft) -> Draft) {
        if (outcome.value != null) return // ya guardada, guardando o cerrada
        draft.update(change)
    }

    companion object {
        /** Argumento de navegación con el día revisado, en ISO `YYYY-MM-DD`. */
        const val TARGET_ARG = "date"
        private const val DEFAULT_SLEEP = 7f
    }
}
