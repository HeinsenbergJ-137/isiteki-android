package com.isiteki.app.feature.character

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.MilestoneRepository
import com.isiteki.app.domain.repository.ProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Personaje (D-033): tú hoy frente a tu yo futuro, tus horas por área y tus récords e hitos, solo a
 * partir de registros reales.
 */
class CharacterViewModel(
    journal: JournalRepository,
    profiles: ProfileRepository,
    milestones: MilestoneRepository,
) : ViewModel() {

    private val transient = MutableStateFlow(CharacterTransient())

    val state: StateFlow<CharacterUiState> = combine(
        journal.observe(),
        profiles.observeFutureSelf(),
        milestones.observeMilestones(),
        transient,
    ) { j, future, stored, t ->
        characterUiState(CharacterSources(j, future, stored), t)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CharacterUiState())

    /** Toque en una fila de área: la despliega o la pliega. */
    fun toggleArea(area: Area) = transient.update {
        it.copy(expanded = if (area in it.expanded) it.expanded - area else it.expanded + area)
    }

    /** `HITOS (5) ›`: despliega o pliega la lista de hitos. */
    fun toggleMilestones() = transient.update { it.copy(milestonesOpen = !it.milestonesOpen) }
}
