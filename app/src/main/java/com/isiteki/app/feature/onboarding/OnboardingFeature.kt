package com.isiteki.app.feature.onboarding

import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.isiteki.app.IsitekiApp
import com.isiteki.app.container
import com.isiteki.app.navigation.Feature
import com.isiteki.app.navigation.Navigator
import com.isiteki.app.navigation.Routes

/** Onboarding de 7 pasos (D-025). Al terminar, Hoy lo sustituye en la pila. */
object OnboardingFeature : Feature {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            OnboardingViewModel(c.profileRepository, c.onboardingDraftStore, c.dateProvider)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.ONBOARDING) {
            // En debug, DEPURACIÓN también se abre desde aquí: con el escenario «Vacío» no hay Hoy
            // desde el que llegar a Ajustes para apagar el modo prueba (D-019).
            val hasDebug = (LocalContext.current.applicationContext as IsitekiApp).container.debugTools != null
            OnboardingScreen(
                onFinished = { nav.replace(from = Routes.ONBOARDING, to = Routes.TODAY) },
                onOpenDebug = if (hasDebug) ({ nav.open(Routes.SETTINGS) }) else null,
                // Restaurar una copia (D-046): DATOS de Ajustes también funciona sin perfil.
                onOpenBackup = { nav.open(Routes.SETTINGS) },
            )
        }
    }
}
