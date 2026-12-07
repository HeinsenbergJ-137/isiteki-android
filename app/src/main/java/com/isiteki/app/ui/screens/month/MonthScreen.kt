package com.isiteki.app.ui.screens.month

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.theme.IsitekiColors

/** Placeholder hasta el Bloque 2 (cuadrícula mensual + sueño). */
@Composable
fun MonthScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "Mes")
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            SectionLabel("// MES EN CONSTRUCCIÓN")
        }
    }
}
