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
import com.isiteki.app.domain.rules.FocusCheck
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

    override suspend fun start(session: FocusSession, recheck: suspend () -> FocusCheck): FocusStartResult {
        var result: FocusStartResult = FocusStartResult.Started(session)
        dataStore.edit { prefs ->
            val current = read(prefs)
            result = when {
                current != null -> FocusStartResult.Busy(current)
                else -> when (val check = recheck()) {
                    FocusCheck.OK -> FocusStartResult.Started(session).also { write(prefs, session) }
                    else -> FocusStartResult.Rejected(check)
                }
            }
        }
        return result
    }

    override suspend fun update(change: (FocusSession) -> FocusSession?): FocusSession? {
        var updated: FocusSession? = null
        dataStore.edit { prefs ->
            val current = read(prefs) ?: return@edit
            updated = change(current)?.also { write(prefs, it) }
        }
        return updated
    }

    override suspend fun end(sessionId: String) {
        dataStore.edit { prefs -> if (read(prefs)?.id == sessionId) clear(prefs) }
    }

    override fun observeOneMinute(): Flow<Boolean> = dataStore.data.map { it[ONE_MINUTE] ?: false }.distinctUntilChanged()

    /** `Enfoque de 1 minuto`: solo lo escribe DEPURACIÓN (compilación debug). */
    suspend fun setOneMinute(enabled: Boolean) {
        dataStore.edit { it[ONE_MINUTE] = enabled }
    }

    /**
     * La sesión guardada; si falta un campo o es ilegible, ninguna. Una sesión guardada antes de
     * tener id (rama sin fusionar) toma uno fijo derivado de su inicio.
     */
    private fun read(prefs: Preferences): FocusSession? {
        val habitId = prefs[HABIT_ID] ?: return null
        val date = prefs[DATE]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val planned = prefs[PLANNED]?.takeIf { it > 0 } ?: return null
        val started = prefs[STARTED] ?: return null
        val pausedTotal = prefs[PAUSED_TOTAL]?.takeIf { it >= 0 } ?: 0L
        val id = prefs[SESSION_ID] ?: "legacy-$started"
        val revision = prefs[REVISION]?.takeIf { it >= 0 } ?: 0
        val dismissed = prefs[LIVE_DISMISSED] ?: false
        return FocusSession(habitId, date, planned, started, prefs[PAUSED_AT], pausedTotal, id, revision, dismissed)
    }

    private fun write(prefs: MutablePreferences, s: FocusSession) {
        prefs[HABIT_ID] = s.habitId
        prefs[DATE] = s.date.toString()
        prefs[PLANNED] = s.plannedMinutes
        prefs[STARTED] = s.startedAtMillis
        prefs[PAUSED_TOTAL] = s.pausedTotalMillis
        prefs[SESSION_ID] = s.id
        prefs[REVISION] = s.revision
        prefs[LIVE_DISMISSED] = s.liveUpdateDismissed
        val pausedAt = s.pausedAtMillis
        if (pausedAt == null) prefs.remove(PAUSED_AT) else prefs[PAUSED_AT] = pausedAt
    }

    private fun clear(prefs: MutablePreferences) {
        listOf(HABIT_ID, DATE).forEach { prefs.remove(it) }
        prefs.remove(PLANNED)
        listOf(STARTED, PAUSED_AT, PAUSED_TOTAL).forEach { prefs.remove(it) }
        prefs.remove(SESSION_ID)
        prefs.remove(REVISION)
        prefs.remove(LIVE_DISMISSED)
    }

    private companion object {
        val HABIT_ID = stringPreferencesKey("focus_habit_id")
        val DATE = stringPreferencesKey("focus_date")
        val PLANNED = intPreferencesKey("focus_planned_minutes")
        val STARTED = longPreferencesKey("focus_started_at")
        val PAUSED_AT = longPreferencesKey("focus_paused_at")
        val PAUSED_TOTAL = longPreferencesKey("focus_paused_total")
        val SESSION_ID = stringPreferencesKey("focus_session_id")
        val REVISION = intPreferencesKey("focus_revision")
        val LIVE_DISMISSED = booleanPreferencesKey("focus_live_dismissed")
        val ONE_MINUTE = booleanPreferencesKey("debug_focus_one_minute")
    }
}
