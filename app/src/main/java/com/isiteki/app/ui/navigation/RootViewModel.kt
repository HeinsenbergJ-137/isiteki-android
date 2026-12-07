package com.isiteki.app.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.ProfileRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class RootState { LOADING, NEEDS_ONBOARDING, READY }

/** Decide la ruta inicial: onboarding si no hay perfil, Hoy si ya lo hay. */
class RootViewModel(profiles: ProfileRepository) : ViewModel() {
    val state: StateFlow<RootState> = profiles.observeProfile()
        .map { if (it == null) RootState.NEEDS_ONBOARDING else RootState.READY }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RootState.LOADING)
}
