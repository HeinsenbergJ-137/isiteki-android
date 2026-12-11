package com.isiteki.app.feature.month

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import com.isiteki.app.domain.rules.LifeMarkError
import com.isiteki.app.ui.components.DateInRangePickerDialog
import com.isiteki.app.ui.components.DialogButton
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalDate

// Fechas marcadas en VIDA (D-039): la línea de la semana tocada y la hoja para crear o editar.

/** Eventos de las fechas marcadas, para que las partes no reciban el ViewModel. */
internal class LifeMarkActions(
    val onSelectWeek: (Int) -> Unit,
    val onNew: () -> Unit,
    val onOpen: (String) -> Unit,
    val onLabel: (String) -> Unit,
    val onPickDate: (Boolean) -> Unit,
    val onDate: (LocalDate) -> Unit,
    val onSave: () -> Unit,
    val onDelete: () -> Unit,
    val onClose: () -> Unit,
    val onSelectCurrent: () -> Unit,
)

/** Semana tocada: `SEMANA 1.651 · 08/03/2027`, sus líneas `[12/03/2027 · Cumpleaños de mamá]` y `MARCAR FECHA`. */
@Composable
internal fun LifeSelection(life: LifeUi, actions: LifeMarkActions) {
    if (life.selected == null) return
    Spacer(Modifier.height(Spacing.l))
    Text(life.selectedTitle, style = monoStyle(11), color = IsitekiColors.Muted)
    life.selectedMarks.forEach { mark ->
        Text(
            mark.line,
            style = monoStyle(12),
            color = IsitekiColors.White,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { actions.onOpen(mark.id) }
                .padding(vertical = Spacing.s),
        )
    }
    if (life.canMark) {
        LinkLabel("MARCAR FECHA", actions.onNew, Modifier.padding(top = Spacing.s))
    } else {
        Text(lifeMarkErrorText(LifeMarkError.TOO_MANY), style = monoStyle(12), color = IsitekiColors.Muted)
    }
}

/** Marcas fuera de la cuadrícula (se acortó el horizonte): se pueden mover o borrar desde aquí. */
@Composable
internal fun LifeOutsideMarks(life: LifeUi, actions: LifeMarkActions) {
    if (life.outsideMarks.isEmpty()) return
    Spacer(Modifier.height(Spacing.l))
    Text("FUERA DE TU HORIZONTE", style = monoStyle(11), color = IsitekiColors.Muted)
    life.outsideMarks.forEach { mark ->
        Text(
            mark.line,
            style = monoStyle(12),
            color = IsitekiColors.Secondary,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { actions.onOpen(mark.id) }
                .padding(vertical = Spacing.s),
        )
    }
}

/** Hoja recta para crear o editar una fecha marcada: fecha, etiqueta, `GUARDAR` y (si existe) `BORRAR`. */
@Composable
internal fun LifeMarkEditor(editor: LifeMarkEditorUi, actions: LifeMarkActions) {
    AlertDialog(
        onDismissRequest = actions.onClose,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        title = { Text(if (editor.id == null) "MARCAR FECHA" else "FECHA MARCADA", style = monoStyle(13), color = IsitekiColors.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(
                    "${editor.dateText} ›",
                    style = monoStyle(16),
                    color = IsitekiColors.White,
                    modifier = Modifier.clickable(role = Role.Button) { actions.onPickDate(true) }.padding(vertical = Spacing.s),
                )
                IsitekiTextField(value = editor.label, onValueChange = actions.onLabel, placeholder = "Cumpleaños de mamá")
                editor.error?.let { Text("[ $it ]", style = monoStyle(12), color = IsitekiColors.Secondary) }
                if (editor.id != null) {
                    Text(
                        if (editor.confirmDelete) "BORRAR · TOCA OTRA VEZ" else "BORRAR",
                        style = monoStyle(12),
                        color = if (editor.confirmDelete) IsitekiColors.White else IsitekiColors.Secondary,
                        modifier = Modifier.clickable(role = Role.Button, onClick = actions.onDelete).padding(vertical = Spacing.s),
                    )
                }
            }
        },
        confirmButton = { if (editor.canSave) DialogButton("GUARDAR", primary = true, onClick = actions.onSave) },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = actions.onClose) },
    )
    if (editor.pickingDate) {
        DateInRangePickerDialog(
            initial = editor.date,
            min = editor.minDate,
            max = editor.maxDate,
            onPick = actions.onDate,
            onDismiss = { actions.onPickDate(false) },
        )
    }
}
