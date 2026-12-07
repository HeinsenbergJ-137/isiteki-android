package com.isiteki.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.isiteki.app.domain.model.Profile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

val Context.isitekiDataStore: DataStore<Preferences> by preferencesDataStore(name = "isiteki_prefs")

/** Perfil y ajustes guardados en DataStore Preferences. */
class PreferencesStore(private val dataStore: DataStore<Preferences>) {

    /** `null` hasta que se complete el onboarding. */
    val profile: Flow<Profile?> = dataStore.data.map { prefs ->
        val name = prefs[PROFILE_NAME]
        val start = prefs[PROFILE_START_DATE]
        if (name == null || start == null) null else Profile(name = name, startDate = LocalDate.parse(start))
    }

    val notificationsEnabled: Flow<Boolean> = dataStore.data.map { it[NOTIFICATIONS_ENABLED] ?: true }

    suspend fun saveProfile(profile: Profile) {
        dataStore.edit {
            it[PROFILE_NAME] = profile.name
            it[PROFILE_START_DATE] = profile.startDate.toString()
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[NOTIFICATIONS_ENABLED] = enabled }
    }

    private companion object {
        val PROFILE_NAME = stringPreferencesKey("profile_name")
        val PROFILE_START_DATE = stringPreferencesKey("profile_start_date")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
    }
}
