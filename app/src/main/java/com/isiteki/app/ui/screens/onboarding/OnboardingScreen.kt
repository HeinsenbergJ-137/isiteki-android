package com.isiteki.app.ui.screens.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.components.SYSTEM_TAG
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

/** Fase 1: solo el botón INICIAR. La configuración real llega en la Fase 2. */
@Composable
fun OnboardingScreen(onStart: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(IsitekiColors.Black)
            .padding(Spacing.xl),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Spacer(Modifier.height(Spacing.xxxl))
            Text("ISITEKI", style = MaterialTheme.typography.displayLarge, color = IsitekiColors.White)
            Spacer(Modifier.height(Spacing.xs))
            Text(SYSTEM_TAG, style = MaterialTheme.typography.labelMedium, color = IsitekiColors.Muted)
            Spacer(Modifier.height(Spacing.l))
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        }

        OutlinedButton(
            onClick = onStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RectangleShape,
            border = BorderStroke(BorderWidth, IsitekiColors.White),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IsitekiColors.White),
        ) {
            Text("INICIAR", style = MaterialTheme.typography.labelLarge)
        }
    }
}
