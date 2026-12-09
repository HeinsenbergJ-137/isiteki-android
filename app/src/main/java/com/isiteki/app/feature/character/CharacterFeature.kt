package com.isiteki.app.feature.character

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

/** Personaje: tú hoy frente a tu yo futuro, horas por área y récords e hitos (pestaña PERSONAJE, D-033). */
object CharacterFeature : Feature {
    override val tab = Tab(Routes.CHARACTER, "PERSONAJE", R.drawable.ic_tab_character)

    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            CharacterViewModel(c.journalRepository, c.profileRepository, c.milestoneRepository)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.CHARACTER) {
            CharacterScreen(
                onDefineFuture = { nav.open(Routes.settings(Routes.SETTINGS_FOCUS_FUTURE)) },
                onAddPhrase = { area -> nav.open(Routes.settingsFuture(area)) },
            )
        }
    }
}
