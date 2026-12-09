package com.isiteki.app.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.HARD_MODE_HEADER
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitDraftError
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.NEW_HABIT_DEFAULTS
import com.isiteki.app.domain.rules.ONE_HABIT_IS_ENOUGH
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.YESTERDAY_CLOSED
import com.isiteki.app.domain.rules.completionMessage
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.dayCompletion
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.earnedLogs
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.globalProgressText
import com.isiteki.app.domain.rules.habitMinutes
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.isDayOpen
import com.isiteki.app.domain.rules.lateCompletionMessage
import com.isiteki.app.domain.rules.lifeWeekText
import com.isiteki.app.domain.rules.minutesOn
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.scheduledOn
import com.isiteki.app.domain.rules.totalLifeWeeks
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.domain.rules.weekOfLife
import com.isiteki.app.domain.rules.weeklyOn
import com.isiteki.app.domain.rules.weeklyProgress
import com.isiteki.app.ui.formatShortDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Fila de un hábito en una lista de un día (hoy o ayer). */
data class HabitRowUi(
    val id: String,
    val title: String,
    val type: HabitType,
    /** `Cuerpo · 45 min`. */
    val subtitle: String,
    val done: Boolean,
    /** Progreso semanal `1/2` o `2/2 ✓`; `null` en hábitos de días fijos. */
    val weekly: String? = null,
    /** Objetivo semanal ya cumplido: la fila se pinta como hecha. */
    val weeklyMet: Boolean = false,
    /** La semana exige menos que N (D-020): se añade `· semana parcial` en gris. */
    val partialWeek: Boolean = false,
)

/** Celebración micro al marcar (Fase 3, §3.5). [id] distingue dos celebraciones seguidas de la misma fila. */
data class MicroCelebration(
    val id: Long,
    val habitId: String,
    /** `+45 min`. */
    val badge: String,
    /** `+45 min a Cuerpo. Esto se queda.`, o `… Tarde, pero cuenta.` si se marcó ayer. */
    val message: String,
    /** Marcado tarde (pestaña AYER): sin vibración y nunca «DÍA QUE CUENTA». */
    val late: Boolean = false,
    /** Día de la fila celebrada: la misma fila de la otra pestaña no la muestra. */
    val date: LocalDate? = null,
    /** La vibración aún no se ha hecho: se consume una sola vez por celebración. */
    val haptic: Boolean = !late,
)

/** Hoja de añadir o editar hábito (Fase 3, §3.7). */
data class EditorUi(
    /** `null` al añadir. */
    val habitId: String?,
    val draft: HabitDraft,
    val errors: Set<HabitDraftError>,
    /** Pide confirmación para archivar (diálogo de una línea). */
    val confirmArchive: Boolean = false,
    /** Guardando: el botón se apaga hasta que termine. */
    val saving: Boolean = false,
) {
    val canSave: Boolean get() = errors.isEmpty() && !saving
    val isNew: Boolean get() = habitId == null
}

data class TodayUiState(
    val loading: Boolean = true,
    val date: LocalDate? = null,
    /** `MAR 08 DIC · SEMANA 1.534 DE 4.160`. */
    val header: String = "",
    /** `Esta semana no vuelve.` en modo duro. */
    val hardModeLine: String? = null,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val shieldAvailable: Boolean = true,
    /** `Un hábito basta para que hoy cuente.` si hoy aún no hay nada marcado. */
    val nudge: String? = null,
    /** `3/5`: programados de hoy cumplidos / programados. */
    val todayCount: String = "",
    val habits: List<HabitRowUi> = emptyList(),
    val weekly: List<HabitRowUi> = emptyList(),
    val yesterdayDate: LocalDate? = null,
    /** `AYER · LUN 07 DIC  2/4` (sin cuenta si ayer no había días fijos). */
    val yesterdayTitle: String = "",
    /** Punto en la pestaña (`AYER ·`): ayer sigue abierto y tiene hábitos programados sin marcar. */
    val yesterdayDot: Boolean = false,
    val yesterdayHabits: List<HabitRowUi> = emptyList(),
    /** Semanales activos ayer, con lo marcado ayer y el progreso de la semana de ayer. */
    val yesterdayWeekly: List<HabitRowUi> = emptyList(),
    /** Ayer se puede marcar: sigue abierto (D-016). Si no, la pestaña es de solo lectura. */
    val yesterdayEditable: Boolean = false,
    /** `Ayer ya está cerrado.` cuando su revisión ya se confirmó. */
    val yesterdayClosedLine: String? = null,
    /** La revisión de la mañana (sueño y momento) de ayer se puede hacer. */
    val reviewAvailable: Boolean = false,
    /** `HOY +1 h 25 min`. */
    val minutesToday: String = "HOY +0 min",
    /** `Nivel 7 · te faltan 6 h para el 8`. */
    val levelText: String = "",
    val levelProgress: Float = 0f,
    val showEditHint: Boolean = false,
    val streakHelpOpen: Boolean = false,
    val editor: EditorUi? = null,
    val micro: MicroCelebration? = null,
    /** Celebración «DÍA QUE CUENTA» pendiente de mostrar (una vez por día). */
    val fullDay: Boolean = false,
    /** Aviso puntual (toque rechazado). */
    val notice: String? = null,
)

/** Estado efímero de la pantalla (hojas abiertas, celebraciones, avisos). */
private data class Transient(
    val streakHelpOpen: Boolean = false,
    val editor: EditorUi? = null,
    val micro: MicroCelebration? = null,
    val fullDay: Boolean = false,
    val notice: String? = null,
)

/** Pantalla Hoy: racha, hábitos del día y de la semana, horas y nivel en vivo. */
class TodayViewModel(
    private val journal: JournalRepository,
    private val logs: HabitLogRepository,
    private val habits: HabitRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val transient = MutableStateFlow(Transient())
    private var celebrationSeq = 0L
    private var latestSettings = LocalSettings()

    /** Hábitos vistos en el último estado (para abrir la hoja de edición). */
    private var latestHabits: List<HabitWithSchedules> = emptyList()

    /** Días ya celebrados en esta sesión: se reclaman antes de mostrar nada (dos toques seguidos, una celebración). */
    private val celebratedDays = mutableSetOf<LocalDate>()

    val state: StateFlow<TodayUiState> = combine(journal.observe(), settings.observe(), transient) { j, prefs, t ->
        latestSettings = prefs
        latestHabits = j.habits
        val today = j.today
        val profile = j.profile
        val progress = computeProgress(j.habits, j.logs, j.reviews, today)
        val reviewed = j.reviews.map { it.reviewedDate }.toSet()
        val completion = dayCompletion(j.habits, j.logs, today)
        val yesterday = today.previousDay()
        val yesterdayCompletion = dayCompletion(j.habits, j.logs, yesterday)
        val yesterdayOpen = profile != null && yesterday >= profile.startDate && isDayOpen(yesterday, today, reviewed)
        val lifeWeek = profile?.birthDate?.takeIf { it <= today }?.let {
            lifeWeekText(weekOfLife(it, today), totalLifeWeeks(profile.lifeHorizonYears)).uppercase()
        }
        // Solo registros ya llegados (D-011): con la fecha simulada hacia atrás, las marcas
        // posteriores no adelantan el progreso semanal.
        val earned = earnedLogs(j.logs, today)
        val todayHabits = rowsFor(j.habits, earned, today)
        val yesterdayHabits = rowsFor(j.habits, earned, yesterday)
        val yesterdayCount = if (yesterdayCompletion.scheduled ==
            0
        ) {
            ""
        } else {
            "  ${yesterdayCompletion.done}/${yesterdayCompletion.scheduled}"
        }
        TodayUiState(
            loading = false,
            date = today,
            header = listOfNotNull(formatShortDay(today), lifeWeek).joinToString(" · "),
            hardModeLine = HARD_MODE_HEADER.takeIf { prefs.hardMode },
            streak = progress.streak.current,
            bestStreak = progress.streak.best,
            shieldAvailable = progress.streak.shieldAvailable,
            nudge = ONE_HABIT_IS_ENOUGH.takeIf { j.logs.none { it.localDate == today } },
            todayCount = "${completion.done}/${completion.scheduled}",
            habits = todayHabits.first,
            weekly = todayHabits.second,
            yesterdayDate = yesterday,
            yesterdayTitle = "AYER · ${formatShortDay(yesterday)}$yesterdayCount",
            yesterdayDot = yesterdayOpen && yesterdayCompletion.done < yesterdayCompletion.scheduled,
            yesterdayHabits = yesterdayHabits.first,
            yesterdayWeekly = yesterdayHabits.second,
            yesterdayEditable = yesterdayOpen,
            yesterdayClosedLine = YESTERDAY_CLOSED.takeIf { yesterday in reviewed },
            reviewAvailable = profile != null &&
                reviewAvailability(yesterday, today, profile.startDate, yesterday in reviewed) == ReviewAvailability.AVAILABLE,
            minutesToday = "HOY +${formatDuration(minutesOn(j.logs, today))}",
            levelText = globalProgressText(progress.global),
            levelProgress = progress.global.progress,
            showEditHint = !prefs.editHintSeen && (todayHabits.first.isNotEmpty() || todayHabits.second.isNotEmpty()),
            streakHelpOpen = t.streakHelpOpen,
            editor = t.editor,
            micro = t.micro,
            fullDay = t.fullDay,
            notice = t.notice,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    /** Filas de días fijos y de hábitos semanales de [date]. */
    private fun rowsFor(
        all: List<HabitWithSchedules>,
        allLogs: List<HabitLog>,
        date: LocalDate,
    ): Pair<List<HabitRowUi>, List<HabitRowUi>> {
        val logsOfDay = allLogs.filter { it.localDate == date }.associateBy { it.habitId }
        fun row(item: HabitWithSchedules, weekly: String? = null, met: Boolean = false, partial: Boolean = false): HabitRowUi {
            val log = logsOfDay[item.habit.id]
            // Hecha: minutos y área congelados en el registro. Pendiente: los valores actuales.
            val area = log?.areaAtLog ?: item.habit.area
            val minutes = habitMinutes(item.habit.minutes, log).toLong()
            return HabitRowUi(
                id = item.habit.id,
                title = item.habit.title,
                type = item.habit.type,
                subtitle = "${area.displayName} · ${formatDuration(minutes)}",
                done = log != null,
                weekly = weekly,
                weeklyMet = met,
                partialWeek = partial,
            )
        }
        val fixed = scheduledOn(all, date).map { row(it) }
        val weekly = weeklyOn(all, date).map { item ->
            val p = weeklyProgress(item, allLogs, date)!!
            row(item, weekly = p.label, met = p.isMet, partial = p.isPartial)
        }
        return fixed to weekly
    }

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
                    result == LogResult.Ok && done -> celebrate(habitId, date, fromYesterdayTab)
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

    /**
     * Celebra a partir del estado ya escrito, no del que había al tocar: los minutos y el área son
     * los congelados en el registro, y el «DÍA QUE CUENTA» sale aunque las dos últimas filas se
     * marquen tan seguidas que ninguna viera la otra.
     */
    private suspend fun celebrate(habitId: String, date: LocalDate, fromYesterdayTab: Boolean) {
        val after = journal.observe().first()
        val log = after.logs.firstOrNull { it.habitId == habitId && it.localDate == date } ?: return
        // Marcado tarde (ayer): recompensa menor, sin vibración y nunca «DÍA QUE CUENTA».
        val late = fromYesterdayTab || date < after.today
        val fullDay = !late &&
            date == after.today &&
            dayCompletion(after.habits, after.logs, date).isFull &&
            latestSettings.fullDayCelebratedOn != date &&
            celebratedDays.add(date)
        transient.value = transient.value.copy(
            micro = MicroCelebration(
                id = ++celebrationSeq,
                habitId = habitId,
                badge = "+${formatDuration(log.minutes.toLong())}",
                message = if (late) lateCompletionMessage(log.minutes, log.areaAtLog) else completionMessage(log.minutes, log.areaAtLog),
                late = late,
                date = date,
            ),
            fullDay = transient.value.fullDay || fullDay,
        )
        if (fullDay) settings.markFullDayCelebrated(date)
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

    // ---- Hojas ----

    fun openStreakHelp() {
        transient.value = transient.value.copy(streakHelpOpen = true)
    }

    fun closeStreakHelp() {
        transient.value = transient.value.copy(streakHelpOpen = false)
    }

    fun openNewHabit() {
        transient.value = transient.value.copy(editor = EditorUi(null, NEW_HABIT_DEFAULTS, validateHabitDraft(NEW_HABIT_DEFAULTS)))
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
        if (!editor.canSave) return
        // En curso desde ya: un segundo toque en GUARDAR no crea otro hábito.
        transient.value = transient.value.copy(editor = editor.copy(saving = true))
        viewModelScope.launch {
            val result = try {
                editor.habitId?.let { habits.update(it, editor.draft) } ?: habits.create(editor.draft)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (result == HabitWriteResult.Ok) {
                transient.value = transient.value.copy(editor = null)
                if (!editor.isNew) settings.markEditHintSeen()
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
            settings.markEditHintSeen()
            transient.value = transient.value.copy(editor = null)
        }
    }

    // ---- Avisos ----

    private fun notice(text: String) {
        transient.value = transient.value.copy(notice = text)
    }

    /** La pantalla ya mostró el aviso: se consume (efecto de un solo uso, ARCHITECTURE.md §3.5). */
    fun onNoticeShown() {
        transient.value = transient.value.copy(notice = null)
    }

    private fun noticeFor(reason: LogCheck): String = when (reason) {
        LogCheck.OUT_OF_WINDOW -> "Ese día ya está cerrado."
        LogCheck.DAY_CLOSED_BY_REVIEW -> "Ese día ya lo cerraste en la revisión."
        LogCheck.NOT_SCHEDULED -> "Ese hábito no tocaba ese día."
        LogCheck.FUTURE -> "Ese día aún no ha llegado."
        LogCheck.OK -> ""
    }
}
