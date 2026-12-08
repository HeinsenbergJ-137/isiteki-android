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
import kotlinx.coroutines.launch

enum class RootState { LOADING, READY }

/**
 * Decide cuándo pintar la app. Mientras no exista el onboarding nuevo (Fase 4), si no hay perfil
 * se crea el perfil de prueba de la Fase 3 y se entra directamente en Hoy.
 */
class RootViewModel(profiles: ProfileRepository) : ViewModel() {
    val state: StateFlow<RootState> = profiles.observeProfile()
        .map { if (it == null) RootState.LOADING else RootState.READY }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RootState.LOADING)

    init {
        viewModelScope.launch { profiles.ensureDemoProfile() }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { RootViewModel(container().profileRepository) }
        }
    }
}
