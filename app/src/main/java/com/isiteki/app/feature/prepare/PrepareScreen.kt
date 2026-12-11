package com.isiteki.app.feature.prepare

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.ui.components.HabitEditorSheet
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SystemWindow
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/** Eventos del formulario, para que las partes no reciban el ViewModel. */
internal class PrepareActions(
    val onMantra: (String) -> Unit,
    val onGoal: (Int, String) -> Unit,
    val onToggleKeep: (String) -> Unit,
    val onOpenHabit: (String) -> Unit,
    val onNewHabit: () -> Unit,
    val onReflection: (ReflectionField, Int) -> Unit,
    val onOpenReflection: () -> Unit,
    val onLead: (String) -> Unit,
)

/**
 * «Prepara el mes» (D-031). [onDone] recibe el texto del aviso para Mes; [onBack] vuelve a Mes
 * sin guardar. Atrás (el del sistema) tampoco guarda nada.
 */
@Composable
fun PrepareScreen(
    onDone: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PrepareViewModel = viewModel(factory = PrepareFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { state.finished?.let(onDone) }
    val actions = PrepareActions(
        onMantra = viewModel::setMantra,
        onGoal = viewModel::setGoal,
        onToggleKeep = viewModel::toggleKeep,
        onOpenHabit = viewModel::openHabit,
        onNewHabit = viewModel::openNewHabit,
        onReflection = viewModel::setReflection,
        onOpenReflection = viewModel::openReflection,
        onLead = viewModel::toggleLead,
    )
    // Atrás siempre sale sin guardar (D-031); la reflexión se reabre desde su línea del formulario.
    PrepareContent(
        state,
        actions,
        PrepareButtons(
            onDone = viewModel::done,
            onReload = viewModel::reload,
            onBack = onBack,
            onNextReflection = viewModel::finishReflection,
            onSkipReflection = viewModel::skipReflection,
        ),
        modifier = modifier,
    )
    state.editor?.let { editor ->
        HabitEditorSheet(
            editor = editor,
            onChange = viewModel::updateEditor,
            onSave = viewModel::saveEditor,
            onDismiss = viewModel::dismissEditor,
        )
    }
}

/** Acciones de los botones del pie. */
private class PrepareButtons(
    val onDone: () -> Unit,
    val onReload: () -> Unit,
    val onBack: () -> Unit,
    val onNextReflection: () -> Unit,
    val onSkipReflection: () -> Unit,
)

@Composable
private fun PrepareContent(state: PrepareUiState, actions: PrepareActions, buttons: PrepareButtons, modifier: Modifier = Modifier) {
    val reflection = state.reflection?.takeIf { state.reflectionStep && !state.unavailable }
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(state.title)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Spacing.l)) {
            if (!state.loading) {
                SystemWindow(Modifier.fillMaxWidth(), label = reflection?.label ?: state.label) {
                    when {
                        state.unavailable -> Text("Hoy no toca preparar este mes.", style = monoStyle(13), color = IsitekiColors.Secondary)
                        reflection != null -> ReflectionStep(reflection, actions.onReflection)
                        else -> PrepareForm(state, actions)
                    }
                }
            }
            state.error?.let {
                Text("[ $it ]", style = monoStyle(12), color = IsitekiColors.White, modifier = Modifier.padding(top = Spacing.l))
            }
        }
        val button = Modifier.padding(Spacing.l)
        when {
            state.unavailable -> PrimaryButton("VOLVER A MES", onClick = buttons.onBack, modifier = button)
            reflection != null -> Column {
                PrimaryButton("SIGUIENTE", onClick = buttons.onNextReflection, modifier = Modifier.padding(horizontal = Spacing.l))
                Text(
                    "SALTAR",
                    style = monoStyle(12),
                    color = IsitekiColors.Secondary,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clickable(role = Role.Button, onClick = buttons.onSkipReflection)
                        .padding(Spacing.l),
                )
            }
            state.stale -> PrimaryButton("VOLVER A ABRIR", onClick = buttons.onReload, modifier = button)
            else -> PrimaryButton("LISTO", onClick = buttons.onDone, enabled = state.canFinish, modifier = button)
        }
    }
}
