package com.isiteki.app.testing

import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.OnboardingDraftStore
import com.isiteki.app.domain.repository.SettingsRepository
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
}

/** Borrador del onboarding en memoria: sobrevive a recrear el ViewModel, como DataStore. */
class FakeDraftStore : OnboardingDraftStore {
    var saved: String? = null

    override suspend fun loadDraft(): String? = saved

    override suspend fun saveDraft(encoded: String) {
        saved = encoded
    }

    override suspend fun clearDraft() {
        saved = null
    }
}
