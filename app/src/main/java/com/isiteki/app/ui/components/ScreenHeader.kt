package com.isiteki.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

const val SYSTEM_TAG = "// SISTEMA ISITEKI v0.1"

/** Cabecera común: título en Space Grotesk, etiqueta de sistema en mono y una línea fina. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = Spacing.xl, end = Spacing.xl, top = Spacing.xxl),
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineLarge, color = IsitekiColors.White)
        Spacer(Modifier.height(Spacing.xs))
        Text(text = SYSTEM_TAG, style = MaterialTheme.typography.labelMedium, color = IsitekiColors.Muted)
        Spacer(Modifier.height(Spacing.l))
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}
