package com.isiteki.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.theme.IsitekiColors

/** Pantalla vacía con el título «AJUSTES» (Fase 3, §3.1). */
@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "AJUSTES")
    }
}
