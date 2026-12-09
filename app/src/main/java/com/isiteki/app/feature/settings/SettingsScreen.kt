package com.isiteki.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.JetBrainsMono
import com.isiteki.app.ui.theme.Spacing

private val SideMargin = 20.dp

/** Ajustes. Por ahora solo la sección DEPURACIÓN, visible únicamente en la compilación debug (D-019). */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "AJUSTES")
        state.debug?.let { debug ->
            DebugSection(
                debug = debug,
                onTestMode = viewModel::setTestMode,
                onShift = viewModel::shiftDays,
                onToday = viewModel::resetSimulatedDate,
                onScenario = viewModel::loadScenario,
                onAskReset = viewModel::askReset,
            )
            if (debug.confirmReset) {
                ResetDialog(onConfirm = viewModel::confirmReset, onDismiss = viewModel::cancelReset)
            }
        }
    }
}

@Composable
private fun DebugSection(
    debug: DebugUi,
    onTestMode: (Boolean) -> Unit,
    onShift: (Int) -> Unit,
    onToday: () -> Unit,
    onScenario: (String) -> Unit,
    onAskReset: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xl)) {
        item { Label("DEPURACIÓN") }
        item { TestModeRow(debug.testMode, enabled = !debug.busy, onToggle = { onTestMode(!debug.testMode) }) }
        if (debug.testMode) {
            item { Label("FECHA SIMULADA") }
            item {
                Text(
                    debug.simulatedDate,
                    style = mono(14),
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
                    style = mono(12),
                    color = IsitekiColors.Secondary,
                    modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.m),
                )
            }
            item { Label("ESCENARIOS") }
            items(debug.scenarios, key = { it.id }) { scenario ->
                ScenarioRow(scenario, enabled = !debug.busy) { onScenario(scenario.id) }
            }
        } else {
            item { Spacer8() }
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
                HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
            }
        }
        debug.error?.let { error ->
            item { Text(error, style = mono(12), color = IsitekiColors.White, modifier = Modifier.padding(SideMargin)) }
        }
    }
}

@Composable
private fun TestModeRow(active: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(enabled = enabled, role = Role.Switch, onClick = onToggle)
            .semantics { contentDescription = "Modo prueba, ${if (active) "activo" else "apagado"}" }
            .padding(horizontal = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Modo prueba", style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White)
            Text("Otra base de datos. Tus datos reales no se tocan.", style = mono(11), color = IsitekiColors.Muted)
        }
        // Interruptor recto: relleno blanco cuando está activo.
        Box(
            Modifier
                .border(BorderWidth, if (active) IsitekiColors.White else IsitekiColors.Line)
                .background(if (active) IsitekiColors.White else IsitekiColors.Black)
                .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        ) {
            Text(if (active) "SÍ" else "NO", style = mono(12), color = if (active) IsitekiColors.Black else IsitekiColors.Secondary)
        }
    }
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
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
        Text(scenario.description, style = mono(11), color = IsitekiColors.Muted)
    }
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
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
        Text(text, style = mono(12), color = if (enabled) IsitekiColors.White else IsitekiColors.Muted)
    }
}

@Composable
private fun ResetDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = {
            Text(
                "¿Borrar todos tus datos y volver a configurar?",
                style = MaterialTheme.typography.bodyLarge,
                color = IsitekiColors.White,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, shape = RectangleShape) {
                Text("BORRAR", style = mono(12), color = IsitekiColors.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = RectangleShape) {
                Text("CANCELAR", style = mono(12), color = IsitekiColors.Secondary)
            }
        },
    )
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = mono(12).copy(fontWeight = FontWeight.Bold),
        color = IsitekiColors.Muted,
        modifier = Modifier.padding(start = SideMargin, end = SideMargin, top = Spacing.l, bottom = Spacing.s),
    )
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
}

@Composable
private fun Spacer8() = Box(Modifier.height(Spacing.s))

@Composable
private fun mono(size: Int) = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontSize = size.sp)
