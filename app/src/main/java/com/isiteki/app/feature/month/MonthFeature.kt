package com.isiteki.app.feature.month

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.isiteki.app.R
import com.isiteki.app.container
import com.isiteki.app.navigation.Feature
import com.isiteki.app.navigation.Navigator
import com.isiteki.app.navigation.Routes
import com.isiteki.app.navigation.Tab

/** Mes al estilo del método y VIDA (pestaña MES, D-031). */
object MonthFeature : Feature {
    override val tab = Tab(Routes.MONTH, "MES", R.drawable.ic_tab_month)

    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            MonthViewModel(
                dates = c.dateProvider,
                journal = c.journalRepository,
                dayPlans = c.dayPlanRepository,
                monthPlans = c.monthPlanRepository,
                dayNotes = c.dayNoteRepository,
                logs = c.habitLogRepository,
                habits = c.habitRepository,
                settings = c.settingsRepository,
            )
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.MONTH) {
            MonthScreen(
                // Etapa 3 de la Fase 6: abrirá «Prepara el mes» (`nav.open(Routes.prepareMonth(it))`).
                onPrepare = {},
                onSetBirthDate = { nav.open(Routes.settings(Routes.SETTINGS_FOCUS_BIRTH)) },
            )
        }
    }
}
