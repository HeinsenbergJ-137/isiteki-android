package com.isiteki.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.rules.minBirthDate
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import java.time.ZoneOffset
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate

// Selectores comunes del onboarding y de Ajustes: el mismo control en los dos sitios (Fase 4, §8).

/** Botones de texto de los diálogos: mono, rectos. */
@Composable
internal fun DialogButton(text: String, primary: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, shape = RectangleShape) {
        Text(text, style = monoStyle(12), color = if (primary) IsitekiColors.White else IsitekiColors.Secondary)
    }
}

/**
 * Fecha de nacimiento con el DatePicker de Material 3 en modo entrada. Sin fecha elegida, el
 * calendario se abre en enero de [defaultYear]. Solo admite días hasta [today].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BirthDatePickerDialog(
    initial: LocalDate?,
    defaultYear: Int,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val todayMillis = today.toUtcMillis()
    val minMillis = minBirthDate(today).toUtcMillis()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.toUtcMillis(),
        initialDisplayedMonthMillis = (initial ?: LocalDate(defaultYear, 1, 1)).toUtcMillis(),
        yearRange = minBirthDate(today).year..today.year,
        initialDisplayMode = DisplayMode.Input,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in minMillis..todayMillis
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

/**
 * Hora con el TimePicker de Material 3 (24 h) en un diálogo. Con [onClear], un botón `SIN HORA`
 * (plan del día y «Solo hoy», D-028).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(initial: LocalTime, onPick: (LocalTime) -> Unit, onClear: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = IsitekiColors.Black,
                    selectorColor = IsitekiColors.White,
                    timeSelectorSelectedContainerColor = IsitekiColors.White,
                    timeSelectorSelectedContentColor = IsitekiColors.Black,
                ),
            )
        },
        confirmButton = {
            DialogButton("ACEPTAR", primary = true) {
                onPick(LocalTime(state.hour, state.minute))
                onDismiss()
            }
        },
        dismissButton = {
            Row {
                onClear?.let { clear ->
                    DialogButton("SIN HORA", primary = false) {
                        clear()
                        onDismiss()
                    }
                }
                DialogButton("CANCELAR", primary = false, onClick = onDismiss)
            }
        },
    )
}

/** Lista de valores para elegir uno (horizonte de vida, meta en horas). El elegido, relleno blanco. */
@Composable
fun <T> ValuePickerDialog(
    values: List<T>,
    selected: T,
    label: (T) -> String,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (values.indexOf(selected) - 2).coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp), state = listState) {
                items(values) { value ->
                    val on = value == selected
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(if (on) IsitekiColors.White else IsitekiColors.Surface)
                            .clickable(role = Role.RadioButton) {
                                onPick(value)
                                onDismiss()
                            }
                            .padding(horizontal = Spacing.l, vertical = Spacing.m),
                    ) {
                        Text(label(value), style = monoStyle(16), color = if (on) IsitekiColors.Black else IsitekiColors.White)
                    }
                }
            }
        },
        confirmButton = { DialogButton("CANCELAR", primary = false, onClick = onDismiss) },
    )
}

/** Interruptor recto: `SÍ` relleno blanco o `NO` con contorno. [large] para el paso «Modo duro». */
@Composable
fun SquareSwitch(checked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, large: Boolean = false, enabled: Boolean = true) {
    Box(
        modifier
            .size(if (large) 96.dp else 56.dp, if (large) 48.dp else 32.dp)
            .border(BorderWidth, if (checked) IsitekiColors.White else IsitekiColors.Line)
            .background(if (checked) IsitekiColors.White else IsitekiColors.Black)
            .clickable(enabled = enabled, role = Role.Switch, onClick = onToggle)
            .semantics { contentDescription = if (checked) "Activado" else "Desactivado" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (checked) "SÍ" else "NO",
            style = monoStyle(if (large) 16 else 12),
            color = if (checked) IsitekiColors.Black else IsitekiColors.Secondary,
        )
    }
}

/**
 * Miniatura de la vida en semanas: 52 columnas × [years] filas, cuadritos de 2 dp con 1 dp de
 * separación. Vividas rellenas en gris, la actual en blanco, las que quedan con contorno `Line`.
 * [currentWeek] empieza en 1; `null` si no hay fecha de nacimiento.
 */
@Composable
fun LifeGrid(currentWeek: Int?, years: Int, modifier: Modifier = Modifier, cell: Dp = 2.dp, gap: Dp = 1.dp) {
    val step = cell + gap
    Canvas(modifier.size(width = step * 52 - gap, height = step * years - gap)) {
        val c = cell.toPx()
        val s = step.toPx()
        val stroke = 0.5.dp.toPx()
        val now = (currentWeek ?: 0) - 1 // índice de la semana actual (0..)
        for (row in 0 until years) {
            for (col in 0 until 52) {
                val index = row * 52 + col
                val topLeft = Offset(col * s, row * s)
                when {
                    index < now -> drawRect(IsitekiColors.Muted, topLeft, Size(c, c))
                    index == now -> drawRect(IsitekiColors.White, topLeft, Size(c, c))
                    else -> drawRect(
                        IsitekiColors.Line,
                        topLeft + Offset(stroke / 2, stroke / 2),
                        Size(c - stroke, c - stroke),
                        style = Stroke(stroke),
                    )
                }
            }
        }
    }
}

/**
 * Icono de cada área, a trazos rectos: Mente = cuadrado con otro dentro, Cuerpo = cruz,
 * Profesión = tres barras, Familia = dos cuadrados solapados.
 */
@Composable
fun AreaGlyph(
    area: Area,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: androidx.compose.ui.graphics.Color = IsitekiColors.White,
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val st = 1.5.dp.toPx()
        val outline = Stroke(st)
        when (area) {
            Area.MIND -> {
                drawRect(color, Offset(st / 2, st / 2), Size(w - st, w - st), style = outline)
                drawRect(color, Offset(w * 0.32f, w * 0.32f), Size(w * 0.36f, w * 0.36f))
            }
            Area.BODY -> {
                drawRect(color, Offset(w * 0.4f, 0f), Size(w * 0.2f, w))
                drawRect(color, Offset(0f, w * 0.4f), Size(w, w * 0.2f))
            }
            Area.CAREER -> listOf(0.1f, 0.42f, 0.74f).forEach { y -> drawRect(color, Offset(0f, w * y), Size(w, w * 0.16f)) }
            Area.FAMILY -> {
                drawRect(color, Offset(st / 2, st / 2), Size(w * 0.62f, w * 0.62f), style = outline)
                drawRect(color, Offset(w * 0.38f - st / 2, w * 0.38f - st / 2), Size(w * 0.62f, w * 0.62f), style = outline)
            }
        }
    }
}

/** Fila con un enlace de texto pequeño (`cambiar`, `editar`) a la derecha. */
@Composable
fun LinkLabel(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        style = monoStyle(12).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
        color = IsitekiColors.Secondary,
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Spacing.s, horizontal = Spacing.xs),
    )
}

/** Fila de texto + enlace, alineados por la base. */
@Composable
fun TextWithLink(text: String, link: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(), color = IsitekiColors.Secondary)
        LinkLabel(link, onClick)
    }
}

internal fun LocalDate.toUtcMillis(): Long = toJavaLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun utcMillisToDate(millis: Long): LocalDate =
    java.time.Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toKotlinLocalDate()
