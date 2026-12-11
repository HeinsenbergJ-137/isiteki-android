package com.isiteki.app.feature.prepare

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/** Reflexión (si se cierra un mes), mantra, tres objetivos, «Tus hábitos» y protagonista, de arriba abajo. */
@Composable
internal fun ColumnScope.PrepareForm(state: PrepareUiState, actions: PrepareActions) {
    state.reflection?.let { ReflectionSummary(it, actions.onOpenReflection) }
    Heading("MANTRA")
    IsitekiTextField(value = state.mantra, onValueChange = actions.onMantra, placeholder = state.mantraHint)
    Heading("TRES OBJETIVOS")
    state.goals.forEachIndexed { slot, goal ->
        IsitekiTextField(
            value = goal,
            onValueChange = { actions.onGoal(slot, it) },
            placeholder = "Objetivo ${slot + 1} (opcional)",
            modifier = Modifier.padding(bottom = Spacing.s),
        )
    }
    Heading("TUS HÁBITOS")
    state.habits.forEachIndexed { index, habit ->
        if (index > 0) HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        PrepareHabitRow(habit, onOpen = { actions.onOpenHabit(habit.key) }, onToggle = { actions.onToggleKeep(habit.key) })
    }
    Text(
        "+ AÑADIR",
        style = monoStyle(13),
        color = IsitekiColors.White,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = actions.onNewHabit)
            .padding(vertical = Spacing.l),
    )
    Text(state.counter, style = monoStyle(12), color = IsitekiColors.Secondary)
    if (state.crowded) {
        Text(CROWDED_TEXT, style = monoStyle(12), color = IsitekiColors.Muted, modifier = Modifier.padding(top = Spacing.xs))
    }
    LeadSection(state.leadOptions, actions.onLead)
}

@Composable
private fun Heading(text: String) {
    Text(text, style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.padding(top = Spacing.l, bottom = Spacing.s))
}

/** Nombre y detalle (tocar abre la hoja) y `SIGUE` / `FUERA` a la derecha. */
@Composable
private fun PrepareHabitRow(habit: PrepareHabitUi, onOpen: () -> Unit, onToggle: () -> Unit) {
    val color = if (habit.keep) IsitekiColors.White else IsitekiColors.Muted
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(vertical = Spacing.m),
        ) {
            Text(habit.title, style = MaterialTheme.typography.bodyLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (habit.isNew) "NUEVO · ${habit.detail}" else habit.detail,
                style = monoStyle(11),
                color = IsitekiColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            if (habit.keep) "SIGUE" else "FUERA",
            style = monoStyle(12),
            color = color,
            modifier = Modifier
                .clickable(role = Role.Switch, onClick = onToggle)
                .padding(start = Spacing.m, top = Spacing.m, bottom = Spacing.m),
        )
    }
}
