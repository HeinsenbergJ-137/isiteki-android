package com.isiteki.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

val Context.isitekiDataStore: DataStore<Preferences> by preferencesDataStore(name = "isiteki_prefs")

/** Ajustes locales del dispositivo (no se sincronizan). El perfil vive en Room (D-018). */
class PreferencesStore(private val dataStore: DataStore<Preferences>) : SettingsRepository {

    val notificationsEnabled: Flow<Boolean> = dataStore.data.map { it[NOTIFICATIONS_ENABLED] ?: true }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[NOTIFICATIONS_ENABLED] = enabled }
    }

    override fun observe(): Flow<LocalSettings> = dataStore.data.map { prefs ->
        LocalSettings(
            hardMode = prefs[HARD_MODE] ?: true,
            editHintSeen = prefs[EDIT_HINT_SEEN] ?: false,
            fullDayCelebratedOn = prefs[FULL_DAY_CELEBRATED_ON]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        )
    }

    override suspend fun setHardMode(enabled: Boolean) {
        dataStore.edit { it[HARD_MODE] = enabled }
    }

    override suspend fun markEditHintSeen() {
        dataStore.edit { it[EDIT_HINT_SEEN] = true }
    }

    override suspend fun markFullDayCelebrated(date: LocalDate) {
        dataStore.edit { it[FULL_DAY_CELEBRATED_ON] = date.toString() }
    }

    private companion object {
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val HARD_MODE = booleanPreferencesKey("hard_mode")
        val EDIT_HINT_SEEN = booleanPreferencesKey("edit_hint_seen")
        val FULL_DAY_CELEBRATED_ON = stringPreferencesKey("full_day_celebrated_on")
    }
}
