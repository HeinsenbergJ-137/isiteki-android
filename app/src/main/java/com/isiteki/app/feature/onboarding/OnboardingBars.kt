package com.isiteki.app.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.domain.rules.ONBOARDING_STEPS
import com.isiteki.app.domain.rules.OnboardingStep
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/** Flecha atrás, barra de 7 segmentos y `PASO 2/7`. */
@Composable
internal fun TopBar(step: Int, onBack: () -> Unit, onOpenDebug: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(top = Spacing.s)) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            if (step > OnboardingStep.IDENTITY) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable(role = Role.Button, onClick = onBack)
                        .semantics { contentDescription = "Atrás" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("←", style = monoStyle(20), color = IsitekiColors.White)
                }
            } else {
                Spacer(Modifier.width(48.dp))
            }
            Spacer(Modifier.width(Spacing.s))
            Text("PASO $step/$ONBOARDING_STEPS", style = monoStyle(12), color = IsitekiColors.Secondary)
            Spacer(Modifier.weight(1f))
            if (onOpenDebug != null && step == OnboardingStep.IDENTITY) {
                Text(
                    "DEPURACIÓN ›",
                    style = monoStyle(11),
                    color = IsitekiColors.Muted,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onOpenDebug).padding(Spacing.s),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            repeat(ONBOARDING_STEPS) { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(if (i < step) IsitekiColors.White else IsitekiColors.Line),
                )
            }
        }
    }
}

/** Abajo, fijo: `Saltar` (si se puede) y el botón principal ancho. */
@Composable
internal fun BottomBar(state: OnboardingUiState, onNext: () -> Unit, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Side, vertical = Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        if (state.step == OnboardingStep.HABITS) {
            Text(
                state.habitCounter,
                style = monoStyle(12),
                color = if (state.canNext) IsitekiColors.Secondary else IsitekiColors.White,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.error?.let { Text(it, style = monoStyle(12), color = IsitekiColors.White) }
        if (state.canSkip) {
            Text(
                "Saltar",
                style = MaterialTheme.typography.bodyMedium,
                color = IsitekiColors.Muted,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable(role = Role.Button, onClick = onSkip)
                    .padding(Spacing.s),
            )
        }
        PrimaryButton(state.primaryLabel, onClick = onNext, enabled = state.canNext)
    }
}

/** Título (máximo 6 palabras) y, como mucho, una frase de explicación. */
@Composable
internal fun StepTitle(title: String, explanation: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = IsitekiColors.White)
        explanation?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp), color = IsitekiColors.Secondary)
        }
    }
}

@Composable
internal fun FieldLabel(text: String) {
    Text(text, style = monoStyle(12), color = IsitekiColors.Muted)
}
