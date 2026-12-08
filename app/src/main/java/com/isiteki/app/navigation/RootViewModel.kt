package com.isiteki.app.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.isiteki.app.container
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

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { RootViewModel(container().profileRepository) }
        }
    }
}
