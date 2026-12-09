package com.isiteki.app.feature.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.ui.components.DayPlanControls
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SystemWindow
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.SpaceGrotesk
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalTime

/**
 * Plan del día (D-028). [onDone] recibe el texto del aviso para Hoy. Atrás (el del sistema) no
 * guarda nada.
 */
@Composable
fun PlanScreen(
    onDone: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlanViewModel = viewModel(factory = PlanFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { state.finished?.let(onDone) }
    PlanContent(
        state = state,
        actions = PlanActions(viewModel::setTime, viewModel::setMinutes, viewModel::toggleSkip),
        onDone = viewModel::done,
        modifier = modifier,
    )
}

/** Eventos de una fila del plan. */
private class PlanActions(
    val time: (String, LocalTime?) -> Unit,
    val minutes: (String, Int) -> Unit,
    val toggleSkip: (String) -> Unit,
)

@Composable
private fun PlanContent(state: PlanUiState, actions: PlanActions, onDone: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(state.title)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.l, vertical = Spacing.l),
        ) {
            SystemWindow(Modifier.fillMaxWidth(), label = "PLAN") {
                when {
                    state.expired -> Text("Ese día ya pasó.", style = monoStyle(13), color = IsitekiColors.Secondary)
                    !state.loading && state.rows.isEmpty() && state.weekly.isEmpty() ->
                        Text("Ese día no tienes hábitos.", style = monoStyle(13), color = IsitekiColors.Secondary)
                    else -> PlanRows(state, actions)
                }
            }
            state.error?.let {
                Text(it, style = monoStyle(12), color = IsitekiColors.White, modifier = Modifier.padding(top = Spacing.l))
            }
        }
        PrimaryButton("LISTO", onClick = onDone, enabled = state.canSave, modifier = Modifier.padding(Spacing.l))
    }
}

@Composable
private fun PlanRows(state: PlanUiState, actions: PlanActions) {
    state.rows.forEachIndexed { index, row ->
        if (index > 0) HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        PlanRow(row, actions)
    }
    if (state.weekly.isNotEmpty()) {
        Text(
            "ESTA SEMANA",
            style = monoStyle(11),
            color = IsitekiColors.Muted,
            modifier = Modifier.padding(top = if (state.rows.isEmpty()) 0.dp else Spacing.xl, bottom = Spacing.s),
        )
        state.weekly.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
            PlanRow(row, actions)
        }
    }
}

@Composable
private fun PlanRow(row: PlanRowUi, actions: PlanActions) {
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = SpaceGrotesk),
                color = if (row.setting.skipped || row.done) IsitekiColors.Muted else IsitekiColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            row.weekly?.let { Text(it, style = monoStyle(13), color = IsitekiColors.Secondary) }
        }
        if (row.done) {
            Text("HECHO", style = monoStyle(12), color = IsitekiColors.Secondary)
        } else {
            DayPlanControls(
                setting = row.setting,
                skipLabel = "QUITAR",
                restoreLabel = "VOLVER",
                onTime = { actions.time(row.id, it) },
                onMinutes = { actions.minutes(row.id, it) },
                onToggleSkip = { actions.toggleSkip(row.id) },
            )
        }
    }
}
