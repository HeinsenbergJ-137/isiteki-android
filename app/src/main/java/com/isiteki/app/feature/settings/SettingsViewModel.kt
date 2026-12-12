package com.isiteki.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.DEFAULT_LIFE_HORIZON_YEARS
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.BatteryOptimization
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.ProfileWriteResult
import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.SETTING_SAVED
import com.isiteki.app.domain.rules.emptyFutureSelf
import com.isiteki.app.domain.rules.sereneUntil
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.ui.components.SystemNoticeUi
import com.isiteki.app.ui.twoDigits
import com.isiteki.app.ui.weekdayName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number

private data class Transient(val notice: SystemNoticeUi? = null)

internal const val SYSTEM_SETTINGS_UNAVAILABLE = "No se pudieron abrir los ajustes."

/**
 * Ajustes (Fase 4, §8): cada fila abre el mismo control del onboarding y, al guardar, baja la
 * ventana `[ SISTEMA ] Ajuste guardado.`. En debug, la sección DEPURACIÓN va al final (D-019).
 */
class SettingsViewModel(
    private val profiles: ProfileRepository,
    private val settings: SettingsRepository,
    dates: DateProvider,
    private val debug: DebugTools?,
    private val journal: JournalRepository,
    private val version: String,
    private val reminders: ReminderScheduler? = null,
    private val battery: BatteryOptimization? = null,
) : ViewModel() {

    private val debugTransient = MutableStateFlow(DebugTransient())
    private val transient = MutableStateFlow(Transient())
    private var noticeId = 0L

    private val _effect = MutableStateFlow<SettingsEffect?>(null)
    val effect: StateFlow<SettingsEffect?> = _effect

    private val debugState: Flow<DebugUi?> = debugUiFlow(debug, journal, debugTransient)

    /** «Avisos puntuales» (D-029): se vuelve a leer al volver a Ajustes ([refreshSystemSettings]). */
    private val exactAlarms = MutableStateFlow(reminders?.canScheduleExact() ?: true)

    /** Optimización de batería activa (D-038): también se vuelve a leer al volver a Ajustes. */
    private val batteryOptimized = MutableStateFlow(battery?.isActive() ?: false)

    /** Pantalla completa de las alarmas (D-042): también se vuelve a leer al volver a Ajustes. */
    private val fullScreen = MutableStateFlow(reminders?.canUseFullScreen() ?: true)

    private val main: Flow<SettingsUiState> = combine(
        profiles.observeProfile(),
        profiles.observeFutureSelf(),
        settings.observe(),
        dates.today,
        journal.observe(),
    ) { profile, future, local, today, j ->
        SettingsUiState(
            loaded = profile != null,
            today = today,
            name = profile?.name.orEmpty(),
            birthDate = profile?.birthDate,
            birthLabel = profile?.birthDate?.let { "${twoDigits(it.day)}/${twoDigits(it.month.number)}/${it.year}" } ?: "—",
            horizonYears = profile?.lifeHorizonYears ?: DEFAULT_LIFE_HORIZON_YEARS,
            futureSelf = emptyFutureSelf().map { empty -> future.firstOrNull { it.area == empty.area } ?: empty },
            reviewTime = profile?.reviewTime ?: LocalTime(8, 0),
            morningReminder = local.morningReminder,
            eveningTime = local.eveningTime,
            eveningReminder = local.eveningReminder,
            habitAlarms = local.habitAlarmsEnabled,
            hardMode = local.hardMode,
            sounds = local.soundsEnabled,
            sereneLine = sereneUntil(j.reviews, today)?.let { "Modo sereno activo hasta el ${weekdayName(it.dayOfWeek)}" },
            version = version,
        )
    }

    private val system = combine(exactAlarms, batteryOptimized, fullScreen) { exact, saver, full -> Triple(exact, saver, full) }

    val state: StateFlow<SettingsUiState> = combine(main, transient, debugState, system) { m, t, d, sys ->
        m.copy(notice = t.notice, debug = d, exactAlarms = sys.first, batteryOptimized = sys.second, fullScreenAlarms = sys.third)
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

    /** Al volver de los ajustes del sistema: «Avisos puntuales» y la optimización de batería pudieron cambiar. */
    fun refreshSystemSettings() {
        exactAlarms.value = reminders?.canScheduleExact() ?: true
        batteryOptimized.value = battery?.isActive() ?: false
        fullScreen.value = reminders?.canUseFullScreen() ?: true
    }

    /** Ni la pantalla del sistema pedida ni la ficha de la app se dejaron abrir (D-038). */
    fun onSystemSettingsUnavailable() = notice(SYSTEM_SETTINGS_UNAVAILABLE)

    fun setHardMode(enabled: Boolean) = saveLocal { settings.setHardMode(enabled) }

    fun setSounds(enabled: Boolean) = saveLocal { settings.setSoundsEnabled(enabled) }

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

    /** `Enfoque de 1 minuto` (D-032). */
    fun setOneMinuteFocus(enabled: Boolean) = runDebug { it.setOneMinuteFocus(enabled) }

    /** `Simular hito` (D-034): la celebración grande de [type], sin guardarse. */
    fun simulateMilestone(type: MilestoneType) = runDebug { it.simulateMilestone(type) }

    fun onEffectHandled() {
        _effect.value = null
    }

    // ---- Guardado ----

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
