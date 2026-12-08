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

/** Mes: cuadrícula hábitos × días con sueño y momento memorable (pestaña MES). */
object MonthFeature : Feature {
    override val tab = Tab(Routes.MONTH, "MES", R.drawable.ic_tab_month)

    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            MonthViewModel(c.dateProvider, c.habitRepository, c.habitLogRepository, c.morningReviewRepository)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.MONTH) { MonthScreen() }
    }
}
