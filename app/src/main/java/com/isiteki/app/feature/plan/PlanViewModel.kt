package com.isiteki.app.feature.plan

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.PlanResult
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.DaySetting
import com.isiteki.app.domain.rules.PlanCheck
import com.isiteki.app.domain.rules.ReminderInput
import com.isiteki.app.domain.rules.agendaOrder
import com.isiteki.app.domain.rules.daySetting
import com.isiteki.app.domain.rules.habitAlarmCount
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.isPlannableDate
import com.isiteki.app.domain.rules.planWithMinutes
import com.isiteki.app.domain.rules.planWithTime
import com.isiteki.app.domain.rules.scheduledOn
import com.isiteki.app.domain.rules.weeklyOn
import com.isiteki.app.domain.rules.weeklyProgress
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.domain.usecase.toReminderSettings
import com.isiteki.app.navigation.Routes
import kotlin.time.Instant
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
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

/** Fila del plan: un hábito que toca ese día. */
data class PlanRowUi(
    val id: String,
    val title: String,
    /** Ya registrado ese día: solo se muestra `HECHO`, sin controles. */
    val done: Boolean,
    val setting: DaySetting,
    /** `2/3` en los semanales; `null` en los de días fijos. */
    val weekly: String? = null,
)

data class PlanUiState(
    val loading: Boolean = true,
    /** `Plan de hoy` o `Plan de mañana`. */
    val title: String = "",
    val rows: List<PlanRowUi> = emptyList(),
    val weekly: List<PlanRowUi> = emptyList(),
    /** El día ya no se puede planificar (pasó la medianoche con la pantalla abierta). */
    val expired: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    /** Efecto de un solo uso: plan guardado; texto del aviso para Hoy (`Día planificado. 3 avisos.`). */
    val finished: String? = null,
) {
    val canSave: Boolean get() = !loading && !expired && !saving && finished == null
}

/**
 * Plan de un día (D-028): hora, minutos y quitar de cada hábito que toca, en el orden de agenda de
 * al abrir (no cambia al editar). Nada
 * se escribe hasta `LISTO`, que guarda todo en una transacción y marca el día como planificado.
 * El día viaja en la ruta ([Routes.PLAN_DATE_ARG]).
 */
class PlanViewModel(
    savedState: SavedStateHandle,
    private val dates: DateProvider,
    journal: JournalRepository,
    private val plans: DayPlanRepository,
    private val settings: SettingsRepository,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ViewModel() {

    val target: LocalDate = savedState.get<String>(Routes.PLAN_DATE_ARG)?.let(LocalDate::parse) ?: dates.currentDate()

    /** Planes guardados al abrir (foto fija a propósito: base para saber qué cambió). */
    private var original: Map<String, DayPlan> = emptyMap()

    /** Lo que el usuario edita; `null` mientras carga. */
    private val draft = MutableStateFlow<Map<String, DayPlan>?>(null)
    private val status = MutableStateFlow(Status())
    private var latest: Journal? = null

    private data class Status(val saving: Boolean = false, val error: String? = null, val finished: String? = null)

    init {
        viewModelScope.launch {
            original = plans.observePlans().first().filter { it.localDate == target }.associateBy { it.habitId }
            draft.value = original
        }
    }

    val state: StateFlow<PlanUiState> = combine(journal.observe(), draft, status) { j, d, s ->
        latest = j
        planUiState(j, d, s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUiState(title = titleFor(target, dates.today.value)))

    private fun planUiState(j: Journal, d: Map<String, DayPlan>?, s: Status): PlanUiState {
        // Orden fijo mientras la pantalla está abierta: se calcula con los planes de al abrir, así una
        // fila no salta bajo el dedo al darle hora. El orden nuevo se ve en Hoy tras LISTO.
        val plansAtOpen = original.values.toList()
        val logged = j.logs.filter { it.localDate == target }.map { it.habitId }.toSet()
        fun row(habit: Habit, weekly: String? = null) =
            PlanRowUi(habit.id, habit.title, habit.id in logged, daySetting(habit, d?.get(habit.id)), weekly)
        return PlanUiState(
            loading = d == null,
            title = titleFor(target, j.today),
            rows = agendaOrder(scheduledOn(j.habits, target), plansAtOpen, target).map { row(it.habit) },
            weekly = agendaOrder(weeklyOn(j.habits, target), plansAtOpen, target).map {
                row(it.habit, weeklyProgress(it, j.logs, target)?.label)
            },
            expired = !isPlannableDate(target, j.today),
            saving = s.saving,
            error = s.error,
            finished = s.finished,
        )
    }

    fun setTime(habitId: String, time: LocalTime?) = edit(habitId) { plan, habit -> planWithTime(plan, habit, time) }

    fun setMinutes(habitId: String, minutes: Int) = edit(habitId) { plan, habit -> planWithMinutes(plan, habit, minutes) }

    fun toggleSkip(habitId: String) = edit(habitId) { plan, _ -> plan.copy(skipped = !plan.skipped) }

    private fun edit(habitId: String, change: (DayPlan, Habit) -> DayPlan) {
        if (!state.value.canSave) return
        // Con los valores del hábito en el día planificado (D-031): un pendiente del día 1 ya cuenta.
        val habit = latest?.habits?.firstOrNull { it.habit.id == habitId }?.habit?.let { habitOn(it, target) } ?: return
        draft.update { d -> d?.plus(habitId to change(d[habitId] ?: DayPlan(habitId, target), habit)) }
    }

    /**
     * Texto de un `LISTO` rechazado. Si el hábito se registró mientras el plan estaba abierto (botón
     * `HECHO` de un aviso), el borrador lo devuelve a la lista: lo registrado no se quita.
     */
    private fun rejectedError(result: PlanResult): String {
        val logged = result is PlanResult.Rejected && result.reason == PlanCheck.LOGGED
        if (!logged) return "No se pudo guardar el plan. Revisa y vuelve a tocar."
        result as PlanResult.Rejected
        draft.update { d -> d?.get(result.habitId)?.let { d + (result.habitId to it.copy(skipped = false)) } ?: d }
        return "Ya está hecho: no se quita. Vuelve a tocar LISTO."
    }

    /** `LISTO`: guarda solo lo que cambió, en una transacción, y marca el día como planificado. */
    fun done() {
        // Guarda síncrona: un doble toque no guarda dos veces.
        if (!state.value.canSave) return
        val d = draft.value ?: return
        val j = latest ?: return
        status.value = Status(saving = true)
        val changed = d.values.filter { it != (original[it.habitId] ?: DayPlan(it.habitId, target)) }
        viewModelScope.launch {
            try {
                val result = if (changed.isEmpty()) PlanResult.Ok else plans.saveAll(changed)
                if (result != PlanResult.Ok) {
                    status.value = Status(error = rejectedError(result))
                    return@launch
                }
                val prefs = settings.observe().first()
                settings.markDayPlanned(target, dates.currentDate())
                // Mismo criterio que el programador: solo los avisos que aún sonarán (zona e instante de ahora).
                val input = ReminderInput(j.profile, j.habits, d.values, j.logs, j.reviews, prefs.toReminderSettings())
                val alarms = habitAlarmCount(target, Instant.fromEpochMilliseconds(dates.nowMillis()), zone(), input)
                status.value = Status(finished = plannedNotice(alarms))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // La transacción se deshizo entera: se puede volver a tocar LISTO.
                status.value = Status(error = "No se pudo guardar el plan. Vuelve a tocar.")
            }
        }
    }
}

/** `Plan de hoy` o `Plan de mañana`. */
private fun titleFor(target: LocalDate, today: LocalDate): String = if (target > today) "Plan de mañana" else "Plan de hoy"

/** `Día planificado.`, `Día planificado. 1 aviso.` o `Día planificado. 3 avisos.` (sin el `[ SISTEMA ]`). */
internal fun plannedNotice(alarms: Int): String = when (alarms) {
    0 -> "Día planificado."
    1 -> "Día planificado. 1 aviso."
    else -> "Día planificado. $alarms avisos."
}
