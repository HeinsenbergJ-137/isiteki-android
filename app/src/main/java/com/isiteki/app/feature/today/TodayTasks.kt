package com.isiteki.app.feature.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.ui.components.TaskRow
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

/**
 * Bloque `TAREAS` de Hoy (D-041), debajo de los hábitos: las atrasadas, las de hoy y las hechas hoy,
 * marcables aquí. Tocar el título o `INBOX 04 ›` lleva a TAREAS, donde se programan. Sin tareas de hoy
 * ni inbox no se pinta nada.
 */
@Composable
internal fun TodayTasksBlock(onOpenTasks: () -> Unit, viewModel: TodayTasksViewModel = viewModel(factory = TodayFeature.TasksFactory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    // Vibración corta cuando la tarea queda completada de verdad (no al tocar ni al desmarcar).
    // Vibra solo por una tarea completada ahora: al volver a la pantalla o girar el móvil, el contador
    // ya visto no vuelve a vibrar.
    var seenTick by rememberSaveable { mutableIntStateOf(state.doneTick) }
    LaunchedEffect(state.doneTick) {
        if (state.doneTick > seenTick) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        seenTick = state.doneTick
    }
    TodayTasksContent(
        state = state,
        onToggle = viewModel::toggle,
        onOpenTasks = onOpenTasks,
    )
}

@Composable
private fun TodayTasksContent(state: TodayTasksUi, onToggle: (String, Boolean) -> Unit, onOpenTasks: () -> Unit) {
    if (state.isEmpty) return
    Column {
        SectionTitle(listOfNotNull("TAREAS", state.count).joinToString("  "))
        state.rows.forEach { row ->
            TaskRow(
                title = row.title,
                done = row.done,
                onToggle = { onToggle(row.id, !row.done) },
                modifier = Modifier.padding(start = SideMargin - Spacing.m, end = SideMargin),
                label = row.label,
                emphasis = row.overdue,
                onOpen = onOpenTasks,
            )
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        }
        state.notice?.let { Hint("[$it]") }
        state.inbox?.let { inbox ->
            Text(
                inbox,
                style = mono(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onOpenTasks)
                    .padding(horizontal = SideMargin, vertical = Spacing.l),
            )
        }
    }
}
