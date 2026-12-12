package com.isiteki.app.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SystemNotice
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Eventos de TAREAS: lo que la pantalla reenvía al ViewModel. */
internal class TasksActions(
    val onTab: (TasksTab) -> Unit,
    val onDraft: (String) -> Unit,
    val onAdd: () -> Unit,
    val onToggle: (String, Boolean) -> Unit,
    val onOpen: (String) -> Unit,
    val onSheetTitle: (String) -> Unit,
    val onPickDate: (LocalDate?) -> Unit,
    val onPickTime: (LocalTime?) -> Unit,
    val onPickAlarm: (Boolean) -> Unit,
    val onSave: () -> Unit,
    val onAskDelete: () -> Unit,
    val onDelete: () -> Unit,
    val onCloseSheet: () -> Unit,
)

/**
 * TAREAS (D-041). Una acción principal: capturar, con el campo fijo arriba. INBOX guarda lo que aún
 * no tiene día; PRÓXIMO, lo atrasado, lo de hoy y lo que viene. Tocar una tarea abre su hoja.
 */
@Composable
fun TasksScreen(modifier: Modifier = Modifier, viewModel: TasksViewModel = viewModel(factory = TasksFeature.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val actions = TasksActions(
        onTab = viewModel::selectTab,
        onDraft = viewModel::setDraft,
        onAdd = viewModel::add,
        onToggle = viewModel::toggle,
        onOpen = viewModel::open,
        onSheetTitle = viewModel::setSheetTitle,
        onPickDate = viewModel::pickDate,
        onPickTime = viewModel::pickTime,
        onPickAlarm = viewModel::pickAlarm,
        onSave = viewModel::save,
        onAskDelete = viewModel::askDelete,
        onDelete = viewModel::delete,
        onCloseSheet = viewModel::closeSheet,
    )
    // Vibración corta cuando la tarea queda completada de verdad (no al tocar ni al desmarcar).
    // Vibra solo por una tarea completada ahora: al volver a la pantalla o girar el móvil, el contador
    // ya visto no vuelve a vibrar.
    var seenTick by rememberSaveable { mutableIntStateOf(state.doneTick) }
    LaunchedEffect(state.doneTick) {
        if (state.doneTick > seenTick) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        seenTick = state.doneTick
    }
    Box(modifier.fillMaxSize()) {
        TasksContent(state, actions)
        SystemNotice(state.notice, onShown = viewModel::onNoticeShown)
    }
    state.sheet?.let { TaskSheet(it, actions) }
}

@Composable
private fun TasksContent(state: TasksUiState, actions: TasksActions) {
    Column(Modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "Tareas")
        IsitekiTextField(
            value = state.draft,
            onValueChange = actions.onDraft,
            placeholder = if (state.tab == TasksTab.INBOX) "Captura una tarea" else "Añade una tarea para hoy",
            modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.l),
            onDone = actions.onAdd,
        )
        TasksTabs(state.tab, state.inboxCount, actions.onTab)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = SideMargin)) {
            if (!state.loading) {
                when (state.tab) {
                    TasksTab.INBOX -> InboxPage(state, actions)
                    TasksTab.UPCOMING -> UpcomingPage(state, actions)
                }
                DoneToday(state.doneToday, actions)
                Spacer(Modifier.height(Spacing.xl))
            }
        }
    }
}
