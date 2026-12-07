package com.isiteki.app.ui.screens.character

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.repository.DateProvider
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.MorningReviewRepository
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.ui.label
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class AttributeUi(
    val area: Area,
    val label: String,
    val level: Int,
    val xpIntoLevel: Int,
    val xpForNext: Int,
    val progress: Float,
)

data class CharacterUiState(
    val loading: Boolean = true,
    val name: String = "",
    val level: Int = 1,
    val totalXp: Int = 0,
    val xpIntoLevel: Int = 0,
    val xpForNext: Int = 100,
    val progress: Float = 0f,
    val streak: Int = 0,
    val attributes: List<AttributeUi> = Area.entries.map { AttributeUi(it, it.label(), 1, 0, 100, 0f) },
)

/** Personaje: nivel global y los 4 atributos, solo a partir de registros reales. */
class CharacterViewModel(
    dates: DateProvider,
    profiles: ProfileRepository,
    habits: HabitRepository,
    logs: HabitLogRepository,
    reviews: MorningReviewRepository,
) : ViewModel() {

    val state: StateFlow<CharacterUiState> = combine(
        dates.today,
        profiles.observeProfile(),
        habits.observeHabits(),
        logs.observeLogs(),
        reviews.observeReviews(),
    ) { today, profile, allHabits, allLogs, allReviews ->
        val progress = computeProgress(allHabits, allLogs, allReviews, today)
        CharacterUiState(
            loading = false,
            name = profile?.name.orEmpty(),
            level = progress.global.level,
            totalXp = progress.totalXp,
            xpIntoLevel = progress.global.xpIntoLevel,
            xpForNext = progress.global.xpForNext,
            progress = progress.global.progress,
            streak = progress.streak.current,
            attributes = Area.entries.map { area ->
                val info = progress.areas.getValue(area)
                AttributeUi(area, area.label(), info.level, info.xpIntoLevel, info.xpForNext, info.progress)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CharacterUiState())
}
