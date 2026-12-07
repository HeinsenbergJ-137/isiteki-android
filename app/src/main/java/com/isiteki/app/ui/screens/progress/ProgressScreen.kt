package com.isiteki.app.ui.screens.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.theme.IsitekiColors

@Composable
fun ProgressScreen(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "Progreso")
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Text(
                text = "// SIN REGISTROS",
                style = MaterialTheme.typography.labelMedium,
                color = IsitekiColors.Muted,
            )
        }
    }
}
