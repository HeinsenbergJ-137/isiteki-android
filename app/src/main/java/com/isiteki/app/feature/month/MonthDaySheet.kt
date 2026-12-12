package com.isiteki.app.feature.month

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.domain.rules.limitBestOfDay
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/**
 * Hoja del día (D-040, sustituye a la de la cuadrícula): `JUEVES 10 · AYER`, `3 DE 5 · 2 h 55 min`,
 * los hábitos que tocaban con casilla grande (marcables solo con la ventana abierta), el sueño de la
 * noche que terminó ese día y «Lo mejor del día» (editable hoy y ayer abierto). En un día futuro,
 * solo lo que tocará, en gris.
 */
@Composable
internal fun DaySheet(sheet: DaySheetUi, onToggle: (String, Boolean) -> Unit, onBestOfDay: (String) -> Unit, onDismiss: () -> Unit) {
    MonthSheet(onDismiss) {
        Text(sheet.title, style = monoStyle(14), color = IsitekiColors.White)
        sheet.tally?.let { Text(it, style = monoStyle(12), color = IsitekiColors.Secondary) }
        if (sheet.habits.isEmpty()) Text("Nada que hacer ese día.", style = monoStyle(11), color = IsitekiColors.Muted)
        sheet.habits.forEach { habit -> DayHabitRow(habit) { onToggle(habit.id, !habit.done) } }
        if (sheet.tally != null) {
            Row(Modifier.padding(top = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text("SUEÑO", style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.width(56.dp))
                Text(sheet.sleep ?: "—", style = monoStyle(12), color = IsitekiColors.White)
            }
            Text("LO MEJOR DEL DÍA", style = monoStyle(11), color = IsitekiColors.Muted)
            val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp)
            if (sheet.bestOfDayEditable) {
                InlineLineField(
                    initial = sheet.bestOfDay.orEmpty(),
                    limit = ::limitBestOfDay,
                    style = style,
                    placeholder = "Escribe lo mejor de hoy",
                    autoFocus = false,
                    onSave = onBestOfDay,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                )
            } else {
                Text(
                    sheet.bestOfDay ?: "—",
                    style = style,
                    color = if (sheet.bestOfDay !=
                        null
                    ) {
                        IsitekiColors.White
                    } else {
                        IsitekiColors.Muted
                    },
                )
            }
        }
    }
}

/** `[■] Entrenar   semanal · 1/2`; quitado de ese día con `—`; futuro en gris. */
@Composable
private fun DayHabitRow(habit: DayHabitUi, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            // `toggleable`: TalkBack dice si está marcado antes de tocar.
            .toggleable(value = habit.done, enabled = habit.markable, role = Role.Checkbox, onValueChange = { onClick() }),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        if (habit.skipped && !habit.done) {
            Text("—", style = monoStyle(16), color = IsitekiColors.Muted, modifier = Modifier.width(28.dp))
        } else {
            DoneBox(habit.done, size = 28.dp)
        }
        Text(
            habit.title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (habit.future || !(habit.markable || habit.done)) IsitekiColors.Muted else IsitekiColors.White,
            modifier = Modifier.weight(1f),
        )
        habit.weekly?.let { Text(it, style = monoStyle(11), color = IsitekiColors.Muted) }
    }
}
