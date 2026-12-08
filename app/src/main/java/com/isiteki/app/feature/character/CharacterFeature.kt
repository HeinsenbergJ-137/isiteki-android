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

/** Personaje: niveles, atributos y racha (pestaña PERSONAJE). */
object CharacterFeature : Feature {
    override val tab = Tab(Routes.CHARACTER, "PERSONAJE", R.drawable.ic_tab_character)

    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            CharacterViewModel(c.dateProvider, c.profileRepository, c.habitRepository, c.habitLogRepository, c.morningReviewRepository)
        }
    }

    override fun register(graph: NavGraphBuilder, nav: Navigator) {
        graph.composable(Routes.CHARACTER) { CharacterScreen() }
    }
}
