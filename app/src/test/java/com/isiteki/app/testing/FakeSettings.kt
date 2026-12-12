package com.isiteki.app.testing

import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.OnboardingDraftStore
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.LowMoodDismissal
import com.isiteki.app.domain.rules.plannedDatesAfter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Ajustes locales en memoria. */
class FakeSettings(initial: LocalSettings = LocalSettings()) : SettingsRepository {
    val value = MutableStateFlow(initial)

    override fun observe(): Flow<LocalSettings> = value

    override suspend fun setHardMode(enabled: Boolean) {
        value.value = value.value.copy(hardMode = enabled)
    }

    override suspend fun markEditHintSeen() {
        value.value = value.value.copy(editHintSeen = true)
    }

    override suspend fun markFullDayCelebrated(date: LocalDate) {
        value.value = value.value.copy(fullDayCelebratedOn = date)
    }

    override suspend fun setMorningReminder(enabled: Boolean) {
        value.value = value.value.copy(morningReminder = enabled)
    }

    override suspend fun setEveningReminder(enabled: Boolean) {
        value.value = value.value.copy(eveningReminder = enabled)
    }

    override suspend fun setEveningTime(time: LocalTime) {
        value.value = value.value.copy(eveningTime = time)
    }

    override suspend fun setSoundsEnabled(enabled: Boolean) {
        value.value = value.value.copy(soundsEnabled = enabled)
    }

    override suspend fun setHabitAlarmsEnabled(enabled: Boolean) {
        value.value = value.value.copy(habitAlarmsEnabled = enabled)
    }

    override suspend fun setHabitsGrid(grid: Boolean) {
        value.value = value.value.copy(habitsGrid = grid)
    }

    override suspend fun markDayPlanned(date: LocalDate, today: LocalDate) {
        value.value = value.value.copy(plannedDates = plannedDatesAfter(value.value.plannedDates, date, today))
    }

    override suspend fun dismissLowMoodCard(profileId: String, weekStart: LocalDate) {
        value.value = value.value.copy(lowMoodDismissed = value.value.lowMoodDismissed + LowMoodDismissal(profileId, weekStart))
    }
}

/**
 * Borrador del onboarding en memoria: sobrevive a recrear el ViewModel, como DataStore.
 * [finishOnboarding] escribe en [settings] y borra el borrador de una vez, como la escritura única
 * de DataStore. Los `fail*` hacen que la operación siguiente lance una vez.
 */
class FakeDraftStore(val settings: FakeSettings = FakeSettings()) : OnboardingDraftStore {
    var saved: String? = null
    var failNextLoad = false
    var failNextSave = false
    var failNextFinish = false

    override suspend fun loadDraft(): String? {
        if (failNextLoad) {
            failNextLoad = false
            error("E/S al leer")
        }
        return saved
    }

    override suspend fun saveDraft(encoded: String) {
        if (failNextSave) {
            failNextSave = false
            error("E/S al guardar")
        }
        saved = encoded
    }

    override suspend fun clearDraft() {
        saved = null
    }

    override suspend fun finishOnboarding(hardMode: Boolean, eveningTime: LocalTime) {
        if (failNextFinish) {
            failNextFinish = false
            error("la app muere antes de DataStore")
        }
        settings.value.value = settings.value.value.copy(hardMode = hardMode, eveningTime = eveningTime)
        saved = null
    }
}
