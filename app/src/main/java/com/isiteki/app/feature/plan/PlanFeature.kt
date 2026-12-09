package com.isiteki.app.feature.plan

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

/** Plan del día (D-028): hoy o mañana. `LISTO` vuelve a Hoy con el aviso `Día planificado.` */
object PlanFeature : Feature {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            PlanViewModel(createSavedStateHandle(), c.dateProvider, c.journalRepository, c.dayPlanRepository, c.settingsRepository)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.PLAN) {
            PlanScreen(onDone = { notice -> nav.backTo(Routes.TODAY, Routes.NOTICE_RESULT, notice) })
        }
    }
}
