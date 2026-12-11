package com.isiteki.app.ui.components

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.RectangleShape
import com.isiteki.app.ui.theme.IsitekiColors
import kotlinx.datetime.LocalDate

/**
 * Un día entre [min] y [max] (incluidos) con el DatePicker de Material 3 en modo entrada, abierto en
 * [initial]. Fechas marcadas en VIDA (D-039): pasadas y futuras dentro del horizonte.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateInRangePickerDialog(
    initial: LocalDate,
    min: LocalDate,
    max: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val minMillis = min.toUtcMillis()
    val maxMillis = max.toUtcMillis()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.toUtcMillis(),
        initialDisplayedMonthMillis = initial.toUtcMillis(),
        yearRange = min.year..max.year,
        initialDisplayMode = DisplayMode.Input,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in minMillis..maxMillis
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        colors = DatePickerDefaults.colors(containerColor = IsitekiColors.Surface),
        confirmButton = {
            DialogButton("ACEPTAR", primary = true) {
                state.selectedDateMillis?.let { onPick(utcMillisToDate(it)) }
                onDismiss()
            }
        },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = onDismiss) },
    ) {
        DatePicker(state = state, colors = DatePickerDefaults.colors(containerColor = IsitekiColors.Surface))
    }
}
