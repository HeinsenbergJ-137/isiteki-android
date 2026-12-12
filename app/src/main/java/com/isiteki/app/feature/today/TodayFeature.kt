package com.isiteki.app.feature.today

import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

/** Hoy: racha, hábitos del día y de la semana, horas (pestaña HOY). */
object TodayFeature : Feature {
    override val tab = Tab(Routes.TODAY, "HOY", R.drawable.ic_tab_today)

    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            TodayViewModel(
                c.journalRepository,
                c.habitLogRepository,
                c.habitRepository,
                c.dayPlanRepository,
                c.settingsRepository,
                c.soundPlayer,
                c.dateProvider,
                c.focusRepository,
                c.startFocus,
                c.monthPlanRepository,
            )
        }
    }

    /** Bloque de tareas de Hoy (D-041): ViewModel propio, solo con el repositorio de tareas. */
    val TasksFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            TodayTasksViewModel(c.dateProvider, c.taskRepository, c.taskDoneCue)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.TODAY) { entry ->
            // Aviso que deja otra pantalla al volver (p. ej. `Día planificado.` del plan del día).
            val handle = entry.savedStateHandle
            val resultNotice by handle.getStateFlow<String?>(Routes.NOTICE_RESULT, null).collectAsStateWithLifecycle()
            val focusDone by handle.getStateFlow<String?>(Routes.FOCUS_DONE_RESULT, null).collectAsStateWithLifecycle()
            TodayScreen(
                onOpenSettings = { nav.open(Routes.SETTINGS) },
                onOpenReview = { target -> nav.open(Routes.review(target)) },
                onOpenPlan = { date -> nav.open(Routes.plan(date)) },
                onOpenMonth = { nav.openTab(Routes.monthHabits()) },
                onOpenTasks = { nav.openTab(Routes.TASKS) },
                onOpenFocus = { nav.open(Routes.FOCUS) },
                resultNotice = resultNotice,
                onResultNoticeShown = { handle[Routes.NOTICE_RESULT] = null },
                focusDone = focusDone?.let(Routes::parseFocusDone),
                onFocusDoneHandled = { handle[Routes.FOCUS_DONE_RESULT] = null },
            )
        }
    }
}
