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
import com.isiteki.app.domain.rules.AlertStyle
import com.isiteki.app.domain.rules.alertStyleOf
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.components.SelectChip
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/** Hoja recta y negra, sin asa, como la de editar hábito. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MonthSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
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
 * Hoja del hábito (al tocar una tarjeta o un número de la cuadrícula): `% este mes`, veces, minutos,
 * EDITAR, `AVISO · ALARMA` (D-042), `MARCAR COMO PROTAGONISTA` (D-039, solo el mes en curso) y ARCHIVAR.
 */
@Composable
internal fun HabitSheet(
    sheet: HabitSheetUi,
    onEdit: () -> Unit,
    onLead: () -> Unit,
    onAlarm: (Boolean) -> Unit,
    onArchive: () -> Unit,
    onDismiss: () -> Unit,
) {
    MonthSheet(onDismiss) {
        Text(sheet.title, style = MaterialTheme.typography.titleLarge, color = IsitekiColors.White)
        StatRow(sheet.percentLabel, sheet.percent)
        StatRow("VECES", sheet.times)
        StatRow("MINUTOS", sheet.minutes)
        if (sheet.canEdit) {
            PrimaryButton("EDITAR", onClick = onEdit, modifier = Modifier.padding(top = Spacing.s))
            // Cómo suena su aviso (D-042): vale desde ya.
            SectionLabel("// CÓMO SUENA")
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                AlertStyle.entries.forEach { style ->
                    SelectChip(style.label, selected = alertStyleOf(sheet.alarm) == style, onClick = { onAlarm(style == AlertStyle.ALARM) })
                }
            }
            if (sheet.canLead) {
                Text(
                    if (sheet.lead) "QUITAR COMO PROTAGONISTA" else "MARCAR COMO PROTAGONISTA",
                    style = monoStyle(12),
                    color = IsitekiColors.White,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clickable(role = Role.Button, onClick = onLead)
                        .padding(Spacing.m),
                )
            }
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
