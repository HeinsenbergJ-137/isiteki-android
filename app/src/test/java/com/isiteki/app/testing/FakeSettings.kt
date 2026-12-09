package com.isiteki.app.testing

import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.LocalDate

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
}
