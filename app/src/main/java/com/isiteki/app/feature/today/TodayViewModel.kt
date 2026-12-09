package com.isiteki.app.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.rules.DayStatus
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.habitXp
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.scheduledOn
import com.isiteki.app.domain.rules.xpOn
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.ui.formatDay
import com.isiteki.app.ui.label
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

data class TodayHabit(
    val id: String,
    val title: String,
    val type: HabitType,
    val areaLabel: String,
    val xp: Int,
    val done: Boolean,
)

data class TodayUiState(
    val loading: Boolean = true,
    val date: LocalDate? = null,
    val dateLabel: String = "",
    val habits: List<TodayHabit> = emptyList(),
    val level: Int = 1,
    val xpIntoLevel: Int = 0,
    val xpForNext: Int = 100,
    val levelProgress: Float = 0f,
    val xpToday: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val shieldAvailable: Boolean = true,
    val todayStatus: DayStatus = DayStatus.NEUTRAL,
    val yesterdayStatus: DayStatus = DayStatus.NEUTRAL,
    /** Hay revisión matutina de ayer pendiente de confirmar. */
    val reviewAvailable: Boolean = false,
    /** Aviso puntual (toque rechazado). */
    val notice: String? = null,
)

/** Pantalla Hoy: hábitos programados hoy, XP, nivel y racha en vivo. */
class TodayViewModel(
    private val dates: DateProvider,
    journal: JournalRepository,
    private val logs: HabitLogRepository,
) : ViewModel() {

    private val notice = MutableStateFlow<String?>(null)

    val state: StateFlow<TodayUiState> = combine(journal.observe(), notice) { j, currentNotice ->
        val (today, profile, allHabits, allLogs, allReviews) = j
        val progress = computeProgress(allHabits, allLogs, allReviews, today)
        val logsToday = allLogs.filter { it.localDate == today }.associateBy { it.habitId }
        val yesterday = today.previousDay()
        TodayUiState(
            loading = false,
            date = today,
            dateLabel = formatDay(today),
            habits = scheduledOn(allHabits, today).map {
                TodayHabit(
                    id = it.habit.id,
                    title = it.habit.title,
                    type = it.habit.type,
                    areaLabel = it.habit.area.label(),
                    xp = habitXp(it.habit.type, logsToday[it.habit.id]),
                    done = it.habit.id in logsToday,
                )
            },
            level = progress.global.level,
            xpIntoLevel = progress.global.xpIntoLevel,
            xpForNext = progress.global.xpForNext,
            levelProgress = progress.global.progress,
            xpToday = xpOn(allLogs, today),
            streak = progress.streak.current,
            bestStreak = progress.streak.best,
            shieldAvailable = progress.streak.shieldAvailable,
            todayStatus = progress.statusOf(today),
            yesterdayStatus = progress.statusOf(yesterday),
            reviewAvailable = profile != null && reviewAvailability(
                target = yesterday,
                today = today,
                profileStart = profile.startDate,
                alreadyReviewed = allReviews.any { it.reviewedDate == yesterday },
            ) == ReviewAvailability.AVAILABLE,
            notice = currentNotice,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    /**
     * Marca o desmarca en 1 toque. El día se lee del reloj **en el momento del toque**: si ya no
     * coincide con el día que muestra la pantalla (p. ej., 00:00:05 antes del siguiente refresco),
     * el toque se descarta y la lista se actualiza; nunca se escribe en otro día del que se ve.
     * El repositorio lo revalida al escribir y solo acepta hoy (D-014): un toque a las 23:59:59 cuya
     * escritura termine pasada la medianoche se rechaza con [LogCheck.NOT_TODAY] y se recupera en
     * la revisión matutina.
     */
    fun toggle(habitId: String) {
        val current = state.value
        val shownDate = current.date ?: return
        val done = current.habits.firstOrNull { it.id == habitId }?.done ?: return
        if (dates.currentDate() != shownDate) {
            notice.value = "// NUEVO DÍA: LISTA ACTUALIZADA. VUELVE A TOCAR."
            return
        }
        // Un toque mientras se escribe el anterior partiría de un estado viejo: se ignora.
        if (!inFlight.add(habitId)) return
        viewModelScope.launch {
            try {
                val result = logs.setDone(habitId, shownDate, !done)
                if (result is LogResult.Rejected) notice.value = noticeFor(result.reason)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La transacción se deshizo: la marca sigue como estaba y se puede volver a tocar.
                notice.value = "// NO SE PUDO GUARDAR. VUELVE A TOCAR."
            } finally {
                inFlight.remove(habitId)
            }
        }
    }

    /** Día que revisará la revisión matutina si se abre ahora: ayer según el reloj actual. */
    fun reviewTarget(): LocalDate = dates.currentDate().previousDay()

    private val inFlight = mutableSetOf<String>()

    /** La pantalla ya mostró el aviso: se consume (efecto de un solo uso, ARCHITECTURE.md §3.5). */
    fun onNoticeShown() {
        notice.value = null
    }

    private fun noticeFor(reason: LogCheck): String = when (reason) {
        LogCheck.OUT_OF_WINDOW -> "// DÍA CERRADO: FUERA DE LA VENTANA"
        LogCheck.DAY_CLOSED_BY_REVIEW -> "// DÍA CERRADO POR LA REVISIÓN"
        LogCheck.NOT_SCHEDULED -> "// NO PROGRAMADO PARA ESE DÍA"
        LogCheck.FUTURE -> "// DÍA FUTURO"
        LogCheck.NOT_TODAY -> "// SOLO SE EDITA HOY. AYER SE CORRIGE EN LA REVISIÓN."
        LogCheck.OK -> ""
    }
}
