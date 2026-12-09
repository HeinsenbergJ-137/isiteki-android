package com.isiteki.app.feature.review

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.isiteki.app.container
import com.isiteki.app.navigation.Feature
import com.isiteki.app.navigation.Navigator
import com.isiteki.app.navigation.Routes

/** Revisión matutina de ayer (D-003, D-007). Al cerrar vuelve a Hoy, o pasa al plan de hoy (D-028). */
object ReviewFeature : Feature {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            MorningReviewViewModel(
                createSavedStateHandle(),
                c.dateProvider,
                c.profileRepository,
                c.habitRepository,
                c.habitLogRepository,
                c.morningReviewRepository,
                c.settingsRepository,
                c.dayNoteRepository,
            )
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.REVIEW) {
            MorningReviewScreen(
                onClose = { nav.backTo(Routes.TODAY) },
                // Revisión de ayer → plan de hoy: el plan sustituye a la revisión en la pila.
                onPlan = { date -> nav.replace(Routes.REVIEW, Routes.plan(date)) },
            )
        }
    }
}
