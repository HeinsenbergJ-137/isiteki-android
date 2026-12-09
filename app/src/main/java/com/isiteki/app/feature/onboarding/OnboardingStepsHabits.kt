package com.isiteki.app.feature.onboarding

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.SystemWindow
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

// ---- Paso 3 · Tus hábitos ----

@Composable
internal fun ColumnScope.HabitsStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    StepTitle("Tus hábitos", "Empieza con pocos. Entre 3 y 6.")
    SystemWindow(Modifier.fillMaxWidth(), label = "HÁBITOS") {
        state.habits.forEach { habit ->
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable(role = Role.Checkbox) { vm.toggleHabit(habit.id) }
                        .semantics { contentDescription = "${habit.title}, ${if (habit.selected) "marcado" else "sin marcar"}" },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    DoneBox(done = habit.selected, size = 22.dp)
                }
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(role = Role.Button) { vm.openHabit(habit.id) }
                        .padding(vertical = Spacing.s),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        HabitTypeGlyph(habit.type, size = 8.dp, color = if (habit.selected) IsitekiColors.White else IsitekiColors.Muted)
                        Text(
                            habit.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (habit.selected) IsitekiColors.White else IsitekiColors.Secondary,
                        )
                    }
                    Text(habit.detail, style = monoStyle(11), color = IsitekiColors.Muted)
                }
            }
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        }
        Text(
            "+ Crear el mío",
            style = monoStyle(13),
            color = IsitekiColors.White,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = vm::openNewHabit)
                .padding(vertical = Spacing.l),
        )
    }
}
