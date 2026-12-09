package com.isiteki.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.DaySetting
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalTime

// Controles de un día de un hábito (D-028), los mismos en el plan del día y en «Solo hoy»:
// hora (`07:00` o `--:--`), minutos (`45 min`) y quitar o volver. Lo cambiado ese día va en blanco.

/** Hora que se propone si el hábito no tiene ninguna. */
private val SuggestedTime = LocalTime(7, 0)

/**
 * Hora, minutos y quitar/volver de [setting]. Los selectores son estado visual; cada elección se
 * envía al momento. [skipLabel] y [restoreLabel]: `QUITAR`/`VOLVER` o `QUITAR DE HOY`/`VOLVER A HOY`.
 */
@Composable
fun DayPlanControls(
    setting: DaySetting,
    skipLabel: String,
    restoreLabel: String,
    onTime: (LocalTime?) -> Unit,
    onMinutes: (Int) -> Unit,
    onToggleSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickingTime by remember { mutableStateOf(false) }
    var pickingMinutes by remember { mutableStateOf(false) }
    val dim = setting.skipped
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        PlanControl(
            text = setting.time?.let(::formatTime) ?: "--:--",
            color = controlColor(setting.time != null, setting.timeChanged, dim),
            description = "Hora",
            onClick = { pickingTime = true },
        )
        PlanControl(
            text = "${setting.minutes} min",
            color = controlColor(true, setting.minutesChanged, dim),
            description = "Minutos",
            onClick = { pickingMinutes = true },
        )
        PlanControl(
            text = if (setting.skipped) restoreLabel else skipLabel,
            color = if (setting.skipped) IsitekiColors.White else IsitekiColors.Secondary,
            description = null,
            onClick = onToggleSkip,
        )
    }
    if (pickingTime) {
        TimePickerDialog(
            initial = setting.time ?: SuggestedTime,
            onPick = { onTime(it) },
            onDismiss = { pickingTime = false },
            onClear = { onTime(null) },
        )
    }
    if (pickingMinutes) {
        ValuePickerDialog(
            values = setting.minutesOptions,
            selected = setting.minutes,
            label = { "$it min" },
            onPick = onMinutes,
            onDismiss = { pickingMinutes = false },
        )
    }
}

/** Blanco si ese día cambia; gris si no; apagado si no hay valor o el hábito está quitado. */
private fun controlColor(present: Boolean, changed: Boolean, dim: Boolean): Color = when {
    dim || !present -> IsitekiColors.Muted
    changed -> IsitekiColors.White
    else -> IsitekiColors.Secondary
}

/** Control recto de 48 dp de alto con texto mono. */
@Composable
private fun PlanControl(text: String, color: Color, description: String?, onClick: () -> Unit) {
    Box(
        Modifier
            .height(48.dp)
            .border(BorderWidth, IsitekiColors.Line)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { description?.let { contentDescription = "$it: $text" } }
            .padding(horizontal = Spacing.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = monoStyle(14), color = color, maxLines = 1)
    }
}
