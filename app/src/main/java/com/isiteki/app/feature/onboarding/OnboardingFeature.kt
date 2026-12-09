package com.isiteki.app.feature.onboarding

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.isiteki.app.container
import com.isiteki.app.navigation.Feature
import com.isiteki.app.navigation.Navigator
import com.isiteki.app.navigation.Routes

/** Onboarding de 1 pantalla (D-006). Al terminar, Hoy lo sustituye en la pila. */
object OnboardingFeature : Feature {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer { OnboardingViewModel(container().profileRepository) }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.ONBOARDING) {
            OnboardingScreen(onFinished = { nav.replace(from = Routes.ONBOARDING, to = Routes.TODAY) })
        }
    }
}
