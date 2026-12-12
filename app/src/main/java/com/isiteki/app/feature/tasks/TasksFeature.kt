package com.isiteki.app.feature.tasks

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

/** Tareas sueltas e inbox (pestaña TAREAS, D-041): capturar, clarificar y completar. */
object TasksFeature : Feature {
    override val tab = Tab(Routes.TASKS, "TAREAS", R.drawable.ic_tab_tasks)

    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            TasksViewModel(c.dateProvider, c.taskRepository, c.taskDoneCue)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.TASKS) { TasksScreen() }
    }
}
