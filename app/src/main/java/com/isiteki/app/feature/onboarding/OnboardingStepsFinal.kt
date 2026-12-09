package com.isiteki.app.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.components.SquareSwitch
import com.isiteki.app.ui.components.SystemWindow
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

// ---- Paso 5 · Modo duro ----

@Composable
internal fun ColumnScope.HardModeStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    StepTitle("Modo duro")
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Switch) { vm.setHardMode(!state.hardMode) }
            .padding(vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Modo duro", style = MaterialTheme.typography.headlineSmall, color = IsitekiColors.White, modifier = Modifier.weight(1f))
        SquareSwitch(checked = state.hardMode, onToggle = { vm.setHardMode(!state.hardMode) }, large = true)
    }
    SystemWindow(Modifier.fillMaxWidth(), label = "EJEMPLO") {
        Text("«${state.hardModeExample}»", style = monoStyle(15), color = IsitekiColors.White)
    }
    Text(
        "Si dos mañanas seguidas marcas el ánimo bajo, se suaviza solo durante 3 días.",
        style = MaterialTheme.typography.bodyMedium,
        color = IsitekiColors.Muted,
    )
}

// ---- Paso 6 · Tu compañero ----

private val PartnerSees = listOf(
    "hábitos cumplidos y fallados de hoy",
    "tus rachas y tu récord",
    "tu % de la semana",
    "tu año en cuadritos",
    "tus horas por área",
)
private val OnlyYouSee = listOf("tu ánimo", "tus horas de sueño", "tu momento memorable", "tus frases del yo futuro")

@Composable
internal fun ColumnScope.PartnerStep() {
    StepTitle("Tu compañero", "Compartiréis una racha. Cada uno verá qué cumple y qué falla el otro.")
    SystemWindow(Modifier.fillMaxWidth(), label = "COMPAÑERO") {
        Row(Modifier.fillMaxWidth()) {
            PartnerColumn("Tu compañero verá:", PartnerSees, Modifier.weight(1f).padding(end = Spacing.m))
            Box(Modifier.width(1.dp).height(200.dp).background(IsitekiColors.Line))
            PartnerColumn("Solo tú verás:", OnlyYouSee, Modifier.weight(1f).padding(start = Spacing.m))
        }
    }
}

@Composable
private fun PartnerColumn(title: String, items: List<String>, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(title, style = monoStyle(12), color = IsitekiColors.White)
        items.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = IsitekiColors.Secondary) }
    }
}

// ---- Paso 7 · Revisa y empieza ----

@Composable
internal fun ColumnScope.SummaryStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    StepTitle("Revisa y empieza")
    SystemWindow(Modifier.fillMaxWidth(), label = "RESUMEN") {
        state.summary.forEachIndexed { i, block ->
            if (i > 0) HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
            Row(Modifier.fillMaxWidth().padding(vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text(block.text, style = MaterialTheme.typography.bodyMedium, color = IsitekiColors.White, modifier = Modifier.weight(1f))
                LinkLabel("editar", onClick = { vm.editStep(block.step) })
            }
        }
    }
}
