package com.isiteki.app.data.focus

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.FocusStartResult
import com.isiteki.app.domain.rules.FocusSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

/**
 * Sesión de enfoque en el DataStore de ajustes del modo activo (D-032, D-019): el modo prueba tiene
 * la suya y reiniciar los ajustes la borra. Cada operación lee y escribe dentro del mismo `edit`.
 */
class DataStoreFocusRepository(private val dataStore: DataStore<Preferences>) : FocusRepository {

    override fun observe(): Flow<FocusSession?> = dataStore.data.map(::read).distinctUntilChanged()

    override suspend fun start(session: FocusSession): FocusStartResult {
        var result: FocusStartResult = FocusStartResult.Started(session)
        dataStore.edit { prefs ->
            val current = read(prefs)
            if (current != null) {
                result = FocusStartResult.Busy(current)
            } else {
                write(prefs, session)
            }
        }
        return result
    }

    override suspend fun update(habitId: String, change: (FocusSession) -> FocusSession): FocusSession? {
        var updated: FocusSession? = null
        dataStore.edit { prefs ->
            val current = read(prefs)?.takeIf { it.habitId == habitId } ?: return@edit
            updated = change(current).also { write(prefs, it) }
        }
        return updated
    }

    override suspend fun end(habitId: String) {
        dataStore.edit { prefs -> if (read(prefs)?.habitId == habitId) clear(prefs) }
    }

    override fun observeOneMinute(): Flow<Boolean> = dataStore.data.map { it[ONE_MINUTE] ?: false }.distinctUntilChanged()

    /** `Enfoque de 1 minuto`: solo lo escribe DEPURACIÓN (compilación debug). */
    suspend fun setOneMinute(enabled: Boolean) {
        dataStore.edit { it[ONE_MINUTE] = enabled }
    }

    /** La sesión guardada; si falta un campo o es ilegible, ninguna. */
    private fun read(prefs: Preferences): FocusSession? {
        val habitId = prefs[HABIT_ID] ?: return null
        val date = prefs[DATE]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val planned = prefs[PLANNED]?.takeIf { it > 0 } ?: return null
        val started = prefs[STARTED] ?: return null
        val pausedTotal = prefs[PAUSED_TOTAL]?.takeIf { it >= 0 } ?: 0L
        return FocusSession(habitId, date, planned, started, prefs[PAUSED_AT], pausedTotal)
    }

    private fun write(prefs: MutablePreferences, s: FocusSession) {
        prefs[HABIT_ID] = s.habitId
        prefs[DATE] = s.date.toString()
        prefs[PLANNED] = s.plannedMinutes
        prefs[STARTED] = s.startedAtMillis
        prefs[PAUSED_TOTAL] = s.pausedTotalMillis
        val pausedAt = s.pausedAtMillis
        if (pausedAt == null) prefs.remove(PAUSED_AT) else prefs[PAUSED_AT] = pausedAt
    }

    private fun clear(prefs: MutablePreferences) {
        listOf(HABIT_ID, DATE).forEach { prefs.remove(it) }
        prefs.remove(PLANNED)
        listOf(STARTED, PAUSED_AT, PAUSED_TOTAL).forEach { prefs.remove(it) }
    }

    private companion object {
        val HABIT_ID = stringPreferencesKey("focus_habit_id")
        val DATE = stringPreferencesKey("focus_date")
        val PLANNED = intPreferencesKey("focus_planned_minutes")
        val STARTED = longPreferencesKey("focus_started_at")
        val PAUSED_AT = longPreferencesKey("focus_paused_at")
        val PAUSED_TOTAL = longPreferencesKey("focus_paused_total")
        val ONE_MINUTE = booleanPreferencesKey("debug_focus_one_minute")
    }
}
