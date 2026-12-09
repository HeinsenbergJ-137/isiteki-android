package com.isiteki.app.feature.character

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.rules.areaProgressText
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.formatHours
import com.isiteki.app.domain.rules.globalProgressText
import com.isiteki.app.domain.rules.lifeWeekText
import com.isiteki.app.domain.rules.totalLifeWeeks
import com.isiteki.app.domain.rules.weekOfLife
import com.isiteki.app.ui.label
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class AttributeUi(
    val area: Area,
    val label: String,
    val level: Int,
    /** `Cuerpo 42 h · nivel 4 · te faltan 8 h para el 5`. */
    val progressText: String,
    val progress: Float,
    val isMastery: Boolean = false,
)

data class CharacterUiState(
    val loading: Boolean = true,
    val name: String = "",
    /** `SEMANA 1.407 DE 4.160` bajo el nombre; `null` sin fecha de nacimiento. */
    val lifeWeek: String? = null,
    val level: Int = 1,
    /** Horas totales: `186 h`. */
    val totalHours: String = "0 h",
    /** `Nivel 7 · te faltan 6 h para el 8`. */
    val levelText: String = "",
    val progress: Float = 0f,
    val streak: Int = 0,
    val attributes: List<AttributeUi> = emptyList(),
)

/** Personaje: nivel global y los 4 atributos, solo a partir de registros reales. */
class CharacterViewModel(journal: JournalRepository) : ViewModel() {

    val state: StateFlow<CharacterUiState> = journal.observe().map { j ->
        val progress = computeProgress(j.habits, j.logs, j.reviews, j.today)
        CharacterUiState(
            loading = false,
            name = j.profile?.name.orEmpty(),
            lifeWeek = j.profile?.let { p ->
                p.birthDate?.takeIf { it <= j.today }?.let {
                    lifeWeekText(weekOfLife(it, j.today), totalLifeWeeks(p.lifeHorizonYears)).uppercase()
                }
            },
            level = progress.global.level,
            totalHours = formatHours(progress.totalMinutes),
            levelText = globalProgressText(progress.global),
            progress = progress.global.progress,
            streak = progress.streak.current,
            attributes = Area.entries.map { area ->
                val info = progress.areas.getValue(area)
                AttributeUi(area, area.label(), info.level, areaProgressText(area, info), info.progress, info.isMastery)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CharacterUiState())
}
