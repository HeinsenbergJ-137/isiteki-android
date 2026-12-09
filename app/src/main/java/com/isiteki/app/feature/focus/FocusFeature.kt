package com.isiteki.app.feature.focus

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.isiteki.app.container
import com.isiteki.app.navigation.Feature
import com.isiteki.app.navigation.Navigator
import com.isiteki.app.navigation.Routes

/**
 * Enfoque (D-032): cuenta atrás de la sesión en curso. `HECHO` registra y vuelve a Hoy, que celebra;
 * `NO` o un día ya cerrado vuelven a Hoy sin registrar.
 */
object FocusFeature : Feature {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            FocusViewModel(c.focusRepository, c.journalRepository, c.habitLogRepository, c.focusNotifier, c.dateProvider)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(
            Routes.FOCUS_PATTERN,
            arguments = listOf(
                navArgument(Routes.FOCUS_FINISH_ARG) {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { entry ->
            FocusScreen(
                askFinish = entry.arguments?.getBoolean(Routes.FOCUS_FINISH_ARG) ?: false,
                onExit = { exit ->
                    when (exit) {
                        is FocusExit.Logged -> nav.backTo(Routes.TODAY, Routes.FOCUS_DONE_RESULT, Routes.focusDone(exit.habitId, exit.date))
                        is FocusExit.Closed -> exit.notice?.let { nav.backTo(Routes.TODAY, Routes.NOTICE_RESULT, it) }
                            ?: nav.backTo(Routes.TODAY)
                    }
                },
            )
        }
    }
}
