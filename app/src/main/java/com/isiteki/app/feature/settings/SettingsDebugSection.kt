package com.isiteki.app.feature.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.ui.components.SquareSwitch
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

// ---- DEPURACIÓN (D-019), al final y solo en debug ----

internal fun LazyListScope.debugSection(
    debug: DebugUi,
    onTestMode: (Boolean) -> Unit,
    onShift: (Int) -> Unit,
    onToday: () -> Unit,
    onScenario: (String) -> Unit,
    onAskReset: () -> Unit,
    onFireReminder: () -> Unit,
    onToggleReminders: () -> Unit,
    onOneMinuteFocus: (Boolean) -> Unit,
    onSimulateMilestone: (MilestoneType) -> Unit,
) {
    item { Label("DEPURACIÓN") }
    item { TestModeRow(debug.testMode, enabled = !debug.busy, onToggle = { onTestMode(!debug.testMode) }) }
    if (debug.testMode) {
        item { Label("FECHA SIMULADA") }
        item {
            Text(
                debug.simulatedDate,
                style = monoStyle(14),
                color = IsitekiColors.White,
                modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.s),
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                SmallButton("−1 DÍA", enabled = !debug.busy, modifier = Modifier.weight(1f)) { onShift(-1) }
                SmallButton("+1 DÍA", enabled = !debug.busy, modifier = Modifier.weight(1f)) { onShift(1) }
                SmallButton("VOLVER A HOY", enabled = !debug.busy, modifier = Modifier.weight(1.6f), onClick = onToday)
            }
        }
        item {
            Text(
                debug.status,
                style = monoStyle(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.m),
            )
        }
        item { Label("ESCENARIOS") }
        items(debug.scenarios, key = { it.id }) { scenario ->
            ScenarioRow(scenario, enabled = !debug.busy) { onScenario(scenario.id) }
        }
    } else {
        item { Spacer(Modifier.height(Spacing.s)) }
        item {
            Text(
                "Reiniciar mis datos",
                style = MaterialTheme.typography.bodyLarge,
                color = IsitekiColors.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !debug.busy, role = Role.Button, onClick = onAskReset)
                    .padding(horizontal = SideMargin, vertical = Spacing.l),
            )
            Divider()
        }
    }
    reminderTools(debug, onFireReminder, onToggleReminders)
    item { Label("ENFOQUE") }
    item {
        DebugSwitchRow(
            title = "Enfoque de 1 minuto",
            hint = "Las sesiones nuevas duran 1 min.",
            checked = debug.oneMinuteFocus,
            enabled = !debug.busy,
            onToggle = { onOneMinuteFocus(!debug.oneMinuteFocus) },
        )
    }
    milestoneTools(debug, onSimulateMilestone)
    debug.error?.let { error ->
        item { Text(error, style = monoStyle(12), color = IsitekiColors.White, modifier = Modifier.padding(SideMargin)) }
    }
}

/** Avisos (D-029) con los datos y la fecha del modo activo: disparar el siguiente y ver los de 36 h. */
private fun LazyListScope.reminderTools(debug: DebugUi, onFire: () -> Unit, onToggle: () -> Unit) {
    item { Label("AVISOS") }
    item { DebugAction("Disparar el siguiente aviso ahora", enabled = !debug.busy, onClick = onFire) }
    debug.firedReminder?.let { fired -> item { DebugLine(fired) } }
    item {
        DebugAction("Ver avisos programados ${if (debug.reminders == null) "▾" else "▴"}", enabled = !debug.busy, onClick = onToggle)
    }
    debug.reminders?.let { lines -> items(lines) { DebugLine(it) } }
}

/** `Simular hito` (D-034): eliges el tipo y la celebración grande se ve sin guardarse. */
private fun LazyListScope.milestoneTools(debug: DebugUi, onSimulate: (MilestoneType) -> Unit) {
    item { Label("HITOS") }
    item { DebugLine("Simular hito: se ve y no se guarda.") }
    item {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.s),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            SimulatedMilestones.forEach { (label, type) ->
                SmallButton(label, enabled = !debug.busy, modifier = Modifier.weight(1f)) { onSimulate(type) }
            }
        }
    }
}

private val SimulatedMilestones = listOf(
    "NIVEL" to MilestoneType.GLOBAL_LEVEL,
    "ÁREA" to MilestoneType.AREA_LEVEL,
    "RACHA" to MilestoneType.STREAK,
    "DOMINIO" to MilestoneType.MASTERY,
)

@Composable
private fun DebugAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = if (enabled) IsitekiColors.White else IsitekiColors.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = Spacing.l),
    )
    Divider()
}

@Composable
private fun DebugLine(text: String) {
    Text(
        text,
        style = monoStyle(11),
        color = IsitekiColors.Secondary,
        modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.xs),
    )
}

@Composable
private fun TestModeRow(active: Boolean, enabled: Boolean, onToggle: () -> Unit) =
    DebugSwitchRow("Modo prueba", "Otra base de datos. Tus datos reales no se tocan.", active, enabled, onToggle)

@Composable
private fun DebugSwitchRow(title: String, hint: String, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(enabled = enabled, role = Role.Switch, onClick = onToggle)
            .semantics { contentDescription = "$title, ${if (checked) "activo" else "apagado"}" }
            .padding(horizontal = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White)
            Text(hint, style = monoStyle(11), color = IsitekiColors.Muted)
        }
        Spacer(Modifier.width(Spacing.m))
        SquareSwitch(checked = checked, onToggle = onToggle, enabled = enabled)
    }
    Divider()
}

@Composable
private fun ScenarioRow(scenario: ScenarioInfo, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = Spacing.m),
    ) {
        Text(scenario.title, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White)
        Text(scenario.description, style = monoStyle(11), color = IsitekiColors.Muted)
    }
    Divider()
}

@Composable
private fun SmallButton(text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(44.dp)
            .border(BorderWidth, if (enabled) IsitekiColors.White else IsitekiColors.Line)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = monoStyle(12), color = if (enabled) IsitekiColors.White else IsitekiColors.Muted)
    }
}
