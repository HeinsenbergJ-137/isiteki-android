package com.isiteki.app.feature.settings

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.isiteki.app.navigation.Feature
import com.isiteki.app.navigation.Navigator
import com.isiteki.app.navigation.Routes

/** Ajustes: se abre desde el engranaje de Hoy. Por ahora vacía; la Fase 4 la construye. */
object SettingsFeature : Feature {
    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.SETTINGS) { SettingsScreen() }
    }
}
