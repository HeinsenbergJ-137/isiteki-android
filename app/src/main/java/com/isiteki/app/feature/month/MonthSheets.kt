package com.isiteki.app.feature.month

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/** Hoja recta y negra, sin asa, como la de editar hábito. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = IsitekiColors.Black,
        dragHandle = null,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SideMargin, vertical = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            content = content,
        )
    }
}

/**
 * Hoja del día (sustituye al pie HUD): fecha, `3/4`, sueño, lo mejor del día y los hábitos que
 * tocaban, marcables solo con la ventana abierta (`checkLog`, el mismo registro que Hoy).
 */
@Composable
internal fun DaySheet(sheet: DaySheetUi, onToggle: (String, Boolean) -> Unit, onDismiss: () -> Unit) {
    MonthSheet(onDismiss) {
        SectionLabel("// ${sheet.title}")
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
            Text(sheet.tally, style = monoStyle(20), color = IsitekiColors.White)
            Text(
                "SUEÑO ${sheet.sleep}",
                style = monoStyle(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.align(Alignment.Bottom),
            )
        }
        Text(
            sheet.bestOfDay ?: "—",
            style = MaterialTheme.typography.bodyLarge,
            color = if (sheet.bestOfDay != null) IsitekiColors.White else IsitekiColors.Muted,
        )
        if (sheet.habits.isEmpty()) SectionLabel("// NADA QUE HACER ESE DÍA")
        sheet.habits.forEach { habit ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = habit.markable, role = Role.Checkbox) { onToggle(habit.id, !habit.done) }
                    .padding(vertical = Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                DoneBox(habit.done, size = 20.dp)
                Text(
                    habit.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (habit.markable || habit.done) IsitekiColors.White else IsitekiColors.Muted,
                )
            }
        }
    }
}

/** Hoja del hábito (al tocar el nombre de una columna): `% este mes`, veces, minutos, EDITAR y ARCHIVAR. */
@Composable
internal fun HabitSheet(sheet: HabitSheetUi, onEdit: () -> Unit, onArchive: () -> Unit, onDismiss: () -> Unit) {
    MonthSheet(onDismiss) {
        Text(sheet.title, style = MaterialTheme.typography.titleLarge, color = IsitekiColors.White)
        StatRow(sheet.percentLabel, sheet.percent)
        StatRow("VECES", sheet.times)
        StatRow("MINUTOS", sheet.minutes)
        if (sheet.canEdit) {
            PrimaryButton("EDITAR", onClick = onEdit, modifier = Modifier.padding(top = Spacing.s))
            Text(
                if (sheet.confirmArchive) "ARCHIVAR · TOCA OTRA VEZ" else "ARCHIVAR",
                style = monoStyle(12),
                color = if (sheet.confirmArchive) IsitekiColors.White else IsitekiColors.Secondary,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable(role = Role.Button, onClick = onArchive)
                    .padding(Spacing.m),
            )
            if (sheet.confirmArchive) {
                Text(
                    "Sus horas se quedan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = IsitekiColors.Muted,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = monoStyle(12), color = IsitekiColors.Muted)
        Text(value, style = monoStyle(16), color = IsitekiColors.White)
    }
}
