package com.isiteki.app.feature.today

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

/** Hoy: misiones del día (pestaña HOY). */
object TodayFeature : Feature {
    override val tab = Tab(Routes.TODAY, "HOY", R.drawable.ic_tab_today)

    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            TodayViewModel(c.dateProvider, c.profileRepository, c.habitRepository, c.habitLogRepository, c.morningReviewRepository)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.TODAY) {
            TodayScreen(onOpenReview = { target -> nav.open(Routes.review(target)) })
        }
    }
}
