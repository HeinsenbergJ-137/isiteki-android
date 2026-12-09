package com.isiteki.app.feature.prepare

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

/** «Prepara el mes» (D-031): se abre desde Mes; `LISTO` vuelve a Mes con `Enero preparado.`. */
object PrepareFeature : Feature {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            PrepareViewModel(createSavedStateHandle(), c.journalRepository, c.monthPlanRepository)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.PREPARE_MONTH) {
            PrepareScreen(
                onDone = { notice -> nav.backTo(Routes.MONTH_PATTERN, Routes.NOTICE_RESULT, notice) },
                onBack = { nav.backTo(Routes.MONTH_PATTERN) },
            )
        }
    }
}
