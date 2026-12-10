package com.isiteki.app.feature.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.DayNoteRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.MorningReviewRepository
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.afterReview
import com.isiteki.app.domain.rules.afterReviewLine
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.dueOn
import com.isiteki.app.domain.rules.isSerene
import com.isiteki.app.domain.rules.isValidMood
import com.isiteki.app.domain.rules.limitBestOfDay
import com.isiteki.app.domain.rules.needsPlan
import com.isiteki.app.domain.rules.normalizeSleepHours
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.reviewItems
import com.isiteki.app.domain.rules.toneFor
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.navigation.Routes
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
    /** Ánimo elegido (1 a 5) o `null`: sin él no se confirma (D-035). */
    val mood: Int? = null,
    val error: String? = null,
    /** Confirmada y hoy sin planificar: se pasa al plan de este día (revisión → plan, D-028). */
    val planNext: LocalDate? = null,
    /** `[ SISTEMA ] Ayer contó. +2 h 10 min.` durante 3 s tras confirmar (D-036); `null` si no hay. */
    val afterLine: String? = null,
) {
    val canConfirm: Boolean get() = phase == ReviewPhase.EDITING && isValidMood(mood)
}

/** Cómo terminó la pantalla: fase final, error, plan siguiente y la línea tras confirmar. */
private data class Ending(val phase: ReviewPhase?, val error: String?, val planNext: LocalDate?, val afterLine: String?)

/** Lo que el usuario está editando. Nada se escribe hasta confirmar. */
private data class Draft(
    val loaded: Boolean = false,
    val items: List<ReviewItem> = emptyList(),
    /** Lo que el usuario vio al abrir: base de las correcciones. */
    val initialDone: Set<String> = emptySet(),
    val done: Set<String> = emptySet(),
    val sleep: Float? = null,
    val moment: String = "",
    val mood: Int? = null,
)

/**
 * Revisión matutina de ayer en 1 pantalla (D-003, D-007). La fecha objetivo se fija al abrir y
 * viaja en la ruta ([Routes.REVIEW_DATE_ARG]), así que sobrevive a la muerte del proceso; si la
 * ventana se cierra con la pantalla abierta (o al restaurarla otro día), pasa a [ReviewPhase.EXPIRED].
 */
class MorningReviewViewModel(
    savedState: SavedStateHandle,
    private val dates: DateProvider,
    private val profiles: ProfileRepository,
    private val habits: HabitRepository,
    private val logs: HabitLogRepository,
    private val reviews: MorningReviewRepository,
    private val settings: SettingsRepository,
    notes: DayNoteRepository,
) : ViewModel() {

    /** Día revisado, fijado al abrir la pantalla. */
    val target: LocalDate = savedState.get<String>(Routes.REVIEW_DATE_ARG)?.let(LocalDate::parse)
        ?: dates.currentDate().previousDay().also { savedState[Routes.REVIEW_DATE_ARG] = it.toString() }

    private val draft = MutableStateFlow(Draft())
    private val outcome = MutableStateFlow<ReviewPhase?>(null)
    private val error = MutableStateFlow<String?>(null)
    private val planNext = MutableStateFlow<LocalDate?>(null)
    private val afterLine = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            // Foto fija a propósito: el borrador parte de lo que había al abrir (D-003).
            val shown = reviewItems(habits.observeHabits().first(), logs.observeLogs().first(), target)
            draft.value = Draft(
                loaded = true,
                items = shown.habits.map {
                    ReviewItem(it.habit.id, it.habit.title, it.habit.type, it.habit.area.label(), done = false)
                },
                initialDone = shown.done,
                done = shown.done,
                // Lo mejor del día que ya se escribiera en Mes (D-031): sale escrito.
                moment = notes.observeNotes().first().firstOrNull { it.date == target }?.bestOfDay.orEmpty(),
            )
        }
    }

    val state: StateFlow<ReviewUiState> = combine(
        dates.today,
        profiles.observeProfile(),
        reviews.observeReviews(),
        draft,
        combine(outcome, error, planNext, afterLine, ::Ending),
    ) { today, profile, allReviews, d, (finalPhase, currentError, next, line) ->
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
            mood = d.mood,
            error = currentError,
            planNext = next,
            afterLine = line,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState(targetLabel = formatDay(target)))

    fun toggle(habitId: String) = editDraft { d ->
        d.copy(done = if (habitId in d.done) d.done - habitId else d.done + habitId)
    }

    /** Elige unas horas; tocar las mismas otra vez las borra (dato opcional). */
    fun setSleep(hours: Float) = editDraft { d -> d.copy(sleep = if (d.sleep == hours) null else normalizeSleepHours(hours)) }

    fun adjustSleep(delta: Float) = editDraft { d -> d.copy(sleep = normalizeSleepHours((d.sleep ?: DEFAULT_SLEEP) + delta)) }

    fun setMoment(text: String) = editDraft { d -> d.copy(moment = limitBestOfDay(text)) }

    /** `¿Cómo estás hoy?`: un toque elige el ánimo (1 a 5, D-035); otro distinto lo cambia. */
    fun setMood(mood: Int) = editDraft { d -> if (isValidMood(mood)) d.copy(mood = mood) else d }

    fun confirm() {
        // Guarda síncrona: `outcome` cambia antes de lanzar la corrutina, así un doble toque
        // no lanza dos confirmaciones aunque la UI aún no haya publicado SAVING.
        if (outcome.value != null || !state.value.canConfirm) return
        val d = draft.value
        outcome.value = ReviewPhase.SAVING
        error.value = null
        viewModelScope.launch {
            val result = try {
                reviews.confirm(ReviewDraft(target, d.initialDone, d.done, d.sleep, d.moment, d.mood))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La transacción se deshizo entera: se puede reintentar sin duplicar nada.
                outcome.value = null
                error.value = "// NO SE PUDO GUARDAR. NO SE CAMBIÓ NADA. REINTENTA."
                return@launch
            }
            if (result == ReviewResult.Ok) {
                planNext.value = todayToPlan()
                afterLine.value = afterReviewText()
            }
            outcome.value = when (result) {
                ReviewResult.Ok -> ReviewPhase.CONFIRMED
                is ReviewResult.Rejected -> when (result.reason) {
                    ReviewAvailability.EXPIRED -> ReviewPhase.EXPIRED
                    ReviewAvailability.ALREADY_DONE -> ReviewPhase.ALREADY_DONE
                    ReviewAvailability.NOT_APPLICABLE, ReviewAvailability.AVAILABLE -> ReviewPhase.NOT_APPLICABLE
                }
                ReviewResult.NoProfile -> ReviewPhase.NOT_APPLICABLE
                // No debería llegar (sin ánimo el botón no se activa): se vuelve a editar.
                ReviewResult.MissingMood -> null
            }
        }
    }

    /** Hoy, si aún pide plan ([needsPlan]); `null` si ya está planificado o no tiene hábitos. */
    private suspend fun todayToPlan(): LocalDate? {
        val today = dates.currentDate()
        val due = dueOn(habits.observeHabits().first(), today)
        return today.takeIf { needsPlan(it, due, settings.observe().first().plannedDates) }
    }

    /**
     * Línea de 3 s tras confirmar (D-036), con el tono del momento y lo ya escrito (las correcciones de
     * la revisión incluidas). Si no se puede calcular, no sale: la revisión ya está guardada.
     */
    private suspend fun afterReviewText(): String? = try {
        val today = dates.currentDate()
        val profile = profiles.observeProfile().first()
        val allHabits = habits.observeHabits().first()
        val allLogs = logs.observeLogs().first()
        val allReviews = reviews.observeReviews().first()
        profile?.let {
            val record = computeProgress(allHabits, allLogs, allReviews, today).streak.best
            val tone = toneFor(settings.observe().first().hardMode, isSerene(allReviews, today))
            afterReviewLine(tone, afterReview(it, allHabits, allLogs, target, today, record))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun editDraft(change: (Draft) -> Draft) {
        if (outcome.value != null) return // ya guardada, guardando o cerrada
        draft.update(change)
    }

    companion object {
        private const val DEFAULT_SLEEP = 7f
    }
}
