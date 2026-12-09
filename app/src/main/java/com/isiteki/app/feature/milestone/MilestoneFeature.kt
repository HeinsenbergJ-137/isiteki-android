package com.isiteki.app.feature.milestone

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.isiteki.app.container
import com.isiteki.app.navigation.Feature

/**
 * Celebración grande de los hitos (D-034): sin ruta ni pestaña, una capa a pantalla completa encima de
 * cualquier pantalla. Los hitos los guarda `CheckMilestones` desde el contenedor; aquí solo se muestran.
 */
object MilestoneFeature : Feature {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val c = container()
            MilestoneViewModel(c.checkMilestones, c.journalRepository, c.settingsRepository, c.soundPlayer, c.debugTools)
        }
    }

    override val overlay: @Composable () -> Unit = { MilestoneOverlay() }
}
