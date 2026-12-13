package com.isiteki.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.OnboardingDraftStore
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.BackupSettings
import com.isiteki.app.domain.rules.DEFAULT_EVENING_TIME
import com.isiteki.app.domain.rules.LowMoodDismissal
import com.isiteki.app.domain.rules.plannedDatesAfter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

val Context.isitekiDataStore: DataStore<Preferences> by preferencesDataStore(name = "isiteki_prefs")

/** Ajustes del modo prueba (D-019): otro archivo, para no tocar nunca los reales. */
val Context.isitekiTestDataStore: DataStore<Preferences> by preferencesDataStore(name = "isiteki_prefs_prueba")

/** Ajustes locales del dispositivo (no se sincronizan). El perfil vive en Room (D-018). */
class PreferencesStore(private val dataStore: DataStore<Preferences>) :
    SettingsRepository,
    OnboardingDraftStore {

    val notificationsEnabled: Flow<Boolean> = dataStore.data.map { it[NOTIFICATIONS_ENABLED] ?: true }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[NOTIFICATIONS_ENABLED] = enabled }
    }

    override fun observe(): Flow<LocalSettings> = dataStore.data.map { prefs ->
        LocalSettings(
            hardMode = prefs[HARD_MODE] ?: true,
            editHintSeen = prefs[EDIT_HINT_SEEN] ?: false,
            fullDayCelebratedOn = prefs[FULL_DAY_CELEBRATED_ON]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            morningReminder = prefs[MORNING_REMINDER] ?: true,
            eveningReminder = prefs[EVENING_REMINDER] ?: true,
            eveningTime = prefs[EVENING_TIME]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: DEFAULT_EVENING_TIME,
            soundsEnabled = prefs[SOUNDS_ENABLED] ?: true,
            habitAlarmsEnabled = prefs[HABIT_ALARMS_ENABLED] ?: true,
            plannedDates = plannedDates(prefs),
            lowMoodDismissed = lowMoodDismissed(prefs),
            habitsGrid = prefs[HABITS_GRID] ?: false,
        )
    }

    /** Días planificados guardados; uno ilegible se ignora. */
    private fun plannedDates(prefs: Preferences): Set<LocalDate> =
        prefs[PLANNED_DATES].orEmpty().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()

    override suspend fun setHardMode(enabled: Boolean) {
        dataStore.edit { it[HARD_MODE] = enabled }
    }

    override suspend fun markEditHintSeen() {
        dataStore.edit { it[EDIT_HINT_SEEN] = true }
    }

    override suspend fun markFullDayCelebrated(date: LocalDate) {
        dataStore.edit { it[FULL_DAY_CELEBRATED_ON] = date.toString() }
    }

    override suspend fun setMorningReminder(enabled: Boolean) {
        dataStore.edit { it[MORNING_REMINDER] = enabled }
    }

    override suspend fun setEveningReminder(enabled: Boolean) {
        dataStore.edit { it[EVENING_REMINDER] = enabled }
    }

    override suspend fun setEveningTime(time: LocalTime) {
        dataStore.edit { it[EVENING_TIME] = time.toString() }
    }

    override suspend fun setSoundsEnabled(enabled: Boolean) {
        dataStore.edit { it[SOUNDS_ENABLED] = enabled }
    }

    override suspend fun setHabitAlarmsEnabled(enabled: Boolean) {
        dataStore.edit { it[HABIT_ALARMS_ENABLED] = enabled }
    }

    override suspend fun setHabitsGrid(grid: Boolean) {
        dataStore.edit { it[HABITS_GRID] = grid }
    }

    override suspend fun markDayPlanned(date: LocalDate, today: LocalDate) {
        // Leer y escribir dentro del mismo `edit`: dos confirmaciones seguidas no se pisan.
        dataStore.edit { prefs ->
            prefs[PLANNED_DATES] = plannedDatesAfter(plannedDates(prefs), date, today).map { it.toString() }.toSet()
        }
    }

    override suspend fun dismissLowMoodCard(profileId: String, weekStart: LocalDate) {
        // Leer y añadir dentro del mismo `edit`: nunca se pierde una semana ya descartada.
        dataStore.edit { it[LOW_MOOD_DISMISSED] = it[LOW_MOOD_DISMISSED].orEmpty() + "$profileId|$weekStart" }
    }

    /** Semanas descartadas, guardadas como `perfil|lunes`; una ilegible se ignora. */
    private fun lowMoodDismissed(prefs: Preferences): Set<LowMoodDismissal> =
        prefs[LOW_MOOD_DISMISSED].orEmpty().mapNotNull { entry ->
            val week = runCatching { LocalDate.parse(entry.substringAfterLast('|')) }.getOrNull()
            week?.takeIf { '|' in entry }?.let { LowMoodDismissal(entry.substringBeforeLast('|'), it) }
        }.toSet()

    override suspend fun loadDraft(): String? = dataStore.data.first()[ONBOARDING_DRAFT]

    override suspend fun saveDraft(encoded: String) {
        dataStore.edit { it[ONBOARDING_DRAFT] = encoded }
    }

    override suspend fun clearDraft() {
        dataStore.edit { it.remove(ONBOARDING_DRAFT) }
    }

    override suspend fun finishOnboarding(hardMode: Boolean, eveningTime: LocalTime) {
        dataStore.edit {
            it[HARD_MODE] = hardMode
            it[EVENING_TIME] = eveningTime.toString()
            it.remove(ONBOARDING_DRAFT)
        }
    }

    /** Desplazamiento de la fecha simulada. Solo se escribe en el DataStore de prueba. */
    val simulatedOffsetDays: Flow<Int> = dataStore.data.map { it[SIMULATED_OFFSET_DAYS] ?: 0 }

    suspend fun setSimulatedOffsetDays(days: Int) {
        dataStore.edit { it[SIMULATED_OFFSET_DAYS] = days }
    }

    /** Ajustes que viajan en una copia de los datos (D-046). */
    suspend fun backupSettings(): BackupSettings = BackupSettings(observe().first(), notificationsEnabled.first())

    /**
     * Pone los ajustes de una copia (D-046) de una vez. La fecha simulada, el borrador y el enfoque no
     * viajan: se quedan como estaban.
     */
    suspend fun restoreBackupSettings(value: BackupSettings) {
        val s = value.settings
        dataStore.edit { prefs ->
            prefs[HARD_MODE] = s.hardMode
            prefs[EDIT_HINT_SEEN] = s.editHintSeen
            s.fullDayCelebratedOn?.let { prefs[FULL_DAY_CELEBRATED_ON] = it.toString() } ?: prefs.remove(FULL_DAY_CELEBRATED_ON)
            prefs[MORNING_REMINDER] = s.morningReminder
            prefs[EVENING_REMINDER] = s.eveningReminder
            prefs[EVENING_TIME] = s.eveningTime.toString()
            prefs[SOUNDS_ENABLED] = s.soundsEnabled
            prefs[HABIT_ALARMS_ENABLED] = s.habitAlarmsEnabled
            prefs[PLANNED_DATES] = s.plannedDates.map { it.toString() }.toSet()
            prefs[LOW_MOOD_DISMISSED] = s.lowMoodDismissed.map { "${it.profileId}|${it.weekStart}" }.toSet()
            prefs[HABITS_GRID] = s.habitsGrid
            prefs[NOTIFICATIONS_ENABLED] = value.notificationsEnabled
            prefs.remove(ONBOARDING_DRAFT)
        }
    }

    /** Borra todos los ajustes de este archivo. */
    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val SIMULATED_OFFSET_DAYS = intPreferencesKey("simulated_offset_days")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val HARD_MODE = booleanPreferencesKey("hard_mode")
        val EDIT_HINT_SEEN = booleanPreferencesKey("edit_hint_seen")
        val FULL_DAY_CELEBRATED_ON = stringPreferencesKey("full_day_celebrated_on")
        val MORNING_REMINDER = booleanPreferencesKey("morning_reminder")
        val EVENING_REMINDER = booleanPreferencesKey("evening_reminder")
        val EVENING_TIME = stringPreferencesKey("evening_time")
        val ONBOARDING_DRAFT = stringPreferencesKey("onboarding_draft")
        val SOUNDS_ENABLED = booleanPreferencesKey("sounds_enabled")
        val HABIT_ALARMS_ENABLED = booleanPreferencesKey("habit_alarms_enabled")
        val PLANNED_DATES = stringSetPreferencesKey("planned_dates")
        val LOW_MOOD_DISMISSED = stringSetPreferencesKey("low_mood_dismissed_weeks")
        val HABITS_GRID = booleanPreferencesKey("month_habits_grid")
    }
}
