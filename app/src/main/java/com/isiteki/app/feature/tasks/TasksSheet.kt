package com.isiteki.app.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import com.isiteki.app.domain.rules.AlertStyle
import com.isiteki.app.domain.rules.alertStyleOf
import com.isiteki.app.ui.components.DateInRangePickerDialog
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.components.SelectChip
import com.isiteki.app.ui.components.TimePickerDialog
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalTime

/** Hora que propone el reloj al poner hora por primera vez. */
private val DefaultTime = LocalTime(9, 0)

/**
 * Hoja de una tarea (D-041): título, cuándo (un toque: `INBOX`, `HOY`, `MAÑANA`, sábado, lunes u
 * `OTRA FECHA`), hora opcional, `GUARDAR` y `BORRAR` (dos toques). La abre el usuario: no es un popup.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskSheet(sheet: TaskSheetUi, actions: TasksActions) {
    ModalBottomSheet(
        onDismissRequest = actions.onCloseSheet,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = IsitekiColors.Black,
        dragHandle = null,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = SideMargin, vertical = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            IsitekiTextField(sheet.title, actions.onSheetTitle, placeholder = "Tarea")
            SectionLabel("// CUÁNDO")
            WhenChips(sheet, actions)
            SectionLabel("// HORA DEL AVISO")
            TimeChips(sheet, actions)
            // Cómo suena (D-042): solo con hora, que es cuando hay aviso.
            if (sheet.time != null) {
                SectionLabel("// CÓMO SUENA")
                AlertChips(sheet.alarm, actions.onPickAlarm)
            }
            sheet.errors.forEach { Text("[${taskErrorText(it)}]", style = monoStyle(12), color = IsitekiColors.White) }
            PrimaryButton("GUARDAR", actions.onSave)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sheet.confirmDelete) LinkLabel("SÍ, BORRAR", actions.onDelete) else LinkLabel("BORRAR", actions.onAskDelete)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhenChips(sheet: TaskSheetUi, actions: TasksActions) {
    var picking by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SelectChip("INBOX", selected = sheet.date == null, onClick = { actions.onPickDate(null) })
        sheet.quick.forEach { quick -> SelectChip(quick.label, selected = quick.selected, onClick = { actions.onPickDate(quick.date) }) }
        SelectChip(sheet.otherDate?.uppercase() ?: "OTRA FECHA", selected = sheet.otherDate != null, onClick = { picking = true })
    }
    if (picking) {
        DateInRangePickerDialog(
            // Una atrasada abre el calendario en hoy: no se programa en el pasado.
            initial = sheet.date?.takeIf { it >= sheet.pickerMin } ?: sheet.pickerMin,
            min = sheet.pickerMin,
            max = sheet.pickerMax,
            onPick = { actions.onPickDate(it) },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun AlertChips(alarm: Boolean, onPick: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        AlertStyle.entries.forEach { style ->
            SelectChip(style.label, selected = alertStyleOf(alarm) == style, onClick = { onPick(style == AlertStyle.ALARM) })
        }
    }
}

@Composable
private fun TimeChips(sheet: TaskSheetUi, actions: TasksActions) {
    var picking by remember { mutableStateOf(false) }
    val hasDate = sheet.date != null
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SelectChip("SIN AVISO", selected = sheet.time == null, onClick = { actions.onPickTime(null) }, enabled = hasDate)
        SelectChip(
            sheet.time?.let(::formatTime) ?: "PONER HORA",
            selected = sheet.time != null,
            onClick = { picking = true },
            enabled = hasDate,
        )
    }
    if (picking) {
        TimePickerDialog(
            initial = sheet.time ?: DefaultTime,
            onPick = { actions.onPickTime(it) },
            onClear = { actions.onPickTime(null) },
            onDismiss = { picking = false },
        )
    }
}
