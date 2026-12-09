package com.isiteki.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.DEFAULT_LIFE_HORIZON_YEARS
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.HabitWriteResult
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.ProfileWriteResult
import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.SETTING_SAVED
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.emptyFutureSelf
import com.isiteki.app.domain.rules.habitDetailText
import com.isiteki.app.domain.rules.habitNameInput
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.isArchivedBy
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.ui.components.EditorUi
import com.isiteki.app.ui.components.SystemNoticeUi
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.twoDigits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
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
import kotlinx.datetime.number

private data class Transient(val editor: EditorUi? = null, val notice: SystemNoticeUi? = null, val reorderFailures: Int = 0)

/**
 * Ajustes (Fase 4, §8): cada fila abre el mismo control del onboarding y, al guardar, baja la
 * ventana `[ SISTEMA ] Ajuste guardado.`. En debug, la sección DEPURACIÓN va al final (D-019).
 */
class SettingsViewModel(
    private val profiles: ProfileRepository,
    private val habits: HabitRepository,
    private val settings: SettingsRepository,
    dates: DateProvider,
    private val debug: DebugTools?,
    journal: JournalRepository,
    private val version: String,
    private val reminders: ReminderScheduler? = null,
) : ViewModel() {

    private val debugTransient = MutableStateFlow(DebugTransient())
    private val transient = MutableStateFlow(Transient())
    private var noticeId = 0L

    private val _effect = MutableStateFlow<SettingsEffect?>(null)
    val effect: StateFlow<SettingsEffect?> = _effect

    private val debugState: Flow<DebugUi?> = debugUiFlow(debug, journal, debugTransient)

    /** «Avisos puntuales» (D-029): se vuelve a leer al volver a Ajustes ([refreshExactAlarms]). */
    private val exactAlarms = MutableStateFlow(reminders?.canScheduleExact() ?: true)

    private val main: Flow<SettingsUiState> = combine(
        profiles.observeProfile(),
        profiles.observeFutureSelf(),
        habits.observeHabits(),
        settings.observe(),
        dates.today,
    ) { profile, future, items, local, today ->
        // Archivado = con efecto hoy o antes (D-002), la misma regla que Mes.
        val (archived, active) = items.partition { isArchivedBy(it, today) }
        fun ui(item: HabitWithSchedules): SettingsHabitUi {
            val pending = item.habit.archivedOn?.takeIf { it > today }
            // `Cuerpo · 45 min · L M X J V · 07:00` (D-028): la hora por defecto, si la tiene.
            val habit = habitOn(item.habit, today)
            val detail = habitDetailText(draftOf(item, today)) +
                (habit.startTime?.let { " · ${formatTime(it)}" } ?: "") +
                (pending?.let { " · se archiva el ${twoDigits(it.day)}/${twoDigits(it.month.number)}" } ?: "")
            return SettingsHabitUi(habit.id, habit.title, detail, habit.type)
        }
        SettingsUiState(
            loaded = profile != null,
            today = today,
            name = profile?.name.orEmpty(),
            birthDate = profile?.birthDate,
            birthLabel = profile?.birthDate?.let { "${twoDigits(it.day)}/${twoDigits(it.month.number)}/${it.year}" } ?: "—",
            horizonYears = profile?.lifeHorizonYears ?: DEFAULT_LIFE_HORIZON_YEARS,
            futureSelf = emptyFutureSelf().map { empty -> future.firstOrNull { it.area == empty.area } ?: empty },
            habits = active.map(::ui),
            archived = archived.map(::ui),
            reviewTime = profile?.reviewTime ?: LocalTime(8, 0),
            morningReminder = local.morningReminder,
            eveningTime = local.eveningTime,
            eveningReminder = local.eveningReminder,
            habitAlarms = local.habitAlarmsEnabled,
            hardMode = local.hardMode,
            sounds = local.soundsEnabled,
            version = version,
        )
    }

    val state: StateFlow<SettingsUiState> = combine(main, transient, debugState, exactAlarms) { m, t, d, exact ->
        m.copy(editor = t.editor, notice = t.notice, reorderFailures = t.reorderFailures, debug = d, exactAlarms = exact)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(debug = debug?.let { DebugUi(it.isTestMode) }))

    // ---- Tú ----

    fun setName(name: String) = saveProfile { profiles.updateName(name) }

    fun setBirthDate(date: LocalDate) = saveProfile { profiles.updateBirthDate(date) }

    fun setLifeHorizon(years: Int) = saveProfile { profiles.updateLifeHorizon(years) }

    // ---- Yo futuro ----

    fun setFutureSelf(area: Area, phrase: String, goalHours: Int) = saveProfile {
        profiles.setFutureSelf(FutureSelf(area, phrase, goalHours))
    }

    // ---- Avisos y modo ----

    fun setReviewTime(time: LocalTime) = saveProfile { profiles.updateReviewTime(time) }

    fun setMorningReminder(enabled: Boolean) = saveLocal { settings.setMorningReminder(enabled) }

    fun setEveningTime(time: LocalTime) = saveLocal { settings.setEveningTime(time) }

    fun setEveningReminder(enabled: Boolean) = saveLocal { settings.setEveningReminder(enabled) }

    fun setHabitAlarms(enabled: Boolean) = saveLocal { settings.setHabitAlarmsEnabled(enabled) }

    /** Al volver de los ajustes del sistema: «Avisos puntuales» pudo cambiar. */
    fun refreshExactAlarms() {
        exactAlarms.value = reminders?.canScheduleExact() ?: true
    }

    fun setHardMode(enabled: Boolean) = saveLocal { settings.setHardMode(enabled) }

    fun setSounds(enabled: Boolean) = saveLocal { settings.setSoundsEnabled(enabled) }

    // ---- Hábitos ----

    /** Nuevo orden tras arrastrar el asa ≡ (de arriba abajo, solo los activos). */
    fun reorder(habitIds: List<String>) = save(onDone = { ok ->
        if (!ok) transient.update { it.copy(reorderFailures = it.reorderFailures + 1) }
    }) { habits.reorder(habitIds) == HabitWriteResult.Ok }

    fun openHabit(habitId: String) {
        val s = state.value
        if (s.habits.none { it.id == habitId }) return
        viewModelScope.launch {
            val item = habitsSnapshot().firstOrNull { it.habit.id == habitId } ?: return@launch
            val draft = draftOf(item, s.today)
            transient.update { it.copy(editor = EditorUi(habitId, draft, validateHabitDraft(draft))) }
        }
    }

    fun updateEditor(value: HabitDraft) {
        val editor = transient.value.editor ?: return
        val cleaned = value.copy(name = habitNameInput(value.name))
        transient.update { it.copy(editor = editor.copy(draft = cleaned, errors = validateHabitDraft(cleaned))) }
    }

    fun dismissEditor() = transient.update { it.copy(editor = null) }

    fun saveEditor() {
        val editor = transient.value.editor ?: return
        val id = editor.habitId ?: return
        if (!editor.canSave) return
        transient.update { it.copy(editor = editor.copy(saving = true)) }
        save(onDone = { ok -> transient.update { t -> t.copy(editor = if (ok) null else t.editor?.copy(saving = false)) } }) {
            habits.update(id, editor.draft) == HabitWriteResult.Ok
        }
    }

    fun askArchive() = transient.update { t -> t.copy(editor = t.editor?.copy(confirmArchive = true)) }

    fun cancelArchive() = transient.update { t -> t.copy(editor = t.editor?.copy(confirmArchive = false)) }

    fun confirmArchive() {
        val id = transient.value.editor?.habitId ?: return
        transient.update { it.copy(editor = null) }
        save { habits.archive(id) == HabitWriteResult.Ok }
    }

    fun onNoticeShown(id: Long) = transient.update { if (it.notice?.id == id) it.copy(notice = null) else it }

    // ---- DEPURACIÓN ----

    fun setTestMode(enabled: Boolean) {
        if (debug == null || enabled == debug.isTestMode) return
        _effect.value = SettingsEffect.SwitchTestMode(enabled)
    }

    fun shiftDays(delta: Int) = runDebug { it.shiftDays(delta) }

    fun resetSimulatedDate() = runDebug { it.resetSimulatedDate() }

    fun loadScenario(id: String) = runDebug(restart = true) { it.loadScenario(id) }

    fun askReset() = debugTransient.update { it.copy(confirmReset = true) }

    fun cancelReset() = debugTransient.update { it.copy(confirmReset = false) }

    fun confirmReset() {
        debugTransient.update { it.copy(confirmReset = false) }
        runDebug(restart = true) { it.resetRealData() }
    }

    /** `Ver avisos programados`: despliega (o pliega) los avisos de las próximas 36 h (D-029). */
    fun toggleReminders() {
        if (debugTransient.value.reminders != null) {
            debugTransient.update { it.copy(reminders = null) }
            return
        }
        runDebug { tools ->
            val lines = tools.upcomingReminders().map(::reminderLine).ifEmpty { listOf(NO_REMINDERS) }
            debugTransient.update { it.copy(reminders = lines) }
        }
    }

    /** `Disparar el siguiente aviso ahora`: lo muestra y dice cuál fue. */
    fun fireNextReminder() = runDebug { tools ->
        val fired = tools.fireNextReminder()
        debugTransient.update { it.copy(fired = fired?.let { r -> "Disparado: ${reminderLine(r)}" } ?: NO_REMINDERS) }
    }

    fun onEffectHandled() {
        _effect.value = null
    }

    // ---- Guardado ----

    private suspend fun habitsSnapshot() = habits.observeHabits().first()

    private fun saveProfile(write: suspend () -> ProfileWriteResult) = save { write() == ProfileWriteResult.OK }

    private fun saveLocal(write: suspend () -> Unit) = save {
        write()
        true
    }

    /** Guarda y, si salió bien, baja el aviso `Ajuste guardado.`; si no, `No se pudo guardar.`. */
    private fun save(onDone: (Boolean) -> Unit = {}, write: suspend () -> Boolean) {
        viewModelScope.launch {
            val ok = try {
                write()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            onDone(ok)
            notice(if (ok) SETTING_SAVED else "No se pudo guardar.")
        }
    }

    private fun notice(text: String) = transient.update { it.copy(notice = SystemNoticeUi(++noticeId, text)) }

    private fun runDebug(restart: Boolean = false, action: suspend (DebugTools) -> Unit) {
        val tools = debug ?: return
        if (debugTransient.value.busy) return
        debugTransient.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                action(tools)
                if (restart) _effect.value = SettingsEffect.RestartUi
                debugTransient.update { it.copy(busy = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                debugTransient.update { it.copy(busy = false, error = e.message ?: "No se pudo.") }
            }
        }
    }
}
