package com.isiteki.app.feature.month

import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.isiteki.app.R
import com.isiteki.app.container
import com.isiteki.app.navigation.Feature
import com.isiteki.app.navigation.Navigator
import com.isiteki.app.navigation.Routes
import com.isiteki.app.navigation.Tab

/** Mes de un vistazo: SEMANA, MES, HÁBITOS y VIDA (pestaña MES, D-031 y D-040). */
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
                lifeMarks = c.lifeMarkRepository,
                savedState = createSavedStateHandle(),
            )
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(
            Routes.MONTH_PATTERN,
            arguments = listOf(
                navArgument(Routes.MONTH_FOCUS_ARG) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            // Aviso que deja «Prepara el mes» al volver (`Enero preparado.`).
            val handle = entry.savedStateHandle
            val resultNotice by handle.getStateFlow<String?>(Routes.NOTICE_RESULT, null).collectAsStateWithLifecycle()
            MonthScreen(
                onPrepare = { nav.open(Routes.prepareMonth(it)) },
                onSetBirthDate = { nav.open(Routes.settings(Routes.SETTINGS_FOCUS_BIRTH)) },
                focusHabits = entry.arguments?.getString(Routes.MONTH_FOCUS_ARG) == Routes.MONTH_FOCUS_HABITS,
                resultNotice = resultNotice,
                onResultNoticeShown = { handle[Routes.NOTICE_RESULT] = null },
            )
        }
    }
}
