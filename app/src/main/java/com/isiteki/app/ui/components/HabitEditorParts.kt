package com.isiteki.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalTime

// Piezas de la hoja de hábito (HabitEditorSheet.kt), separadas para que la hoja quepa en 300 líneas.

/** Hora que se propone al elegir una por primera vez. */
private val SuggestedTime = LocalTime(7, 0)

/**
 * «Hora (opcional)» del hábito (D-028): `Sin hora` (por defecto) o la hora elegida con el selector
 * de [TimePickerDialog]. El diálogo es estado visual; el valor lo guarda quien llama.
 */
@Composable
internal fun HabitTimeField(time: LocalTime?, onChange: (LocalTime?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SelectChip("Sin hora", time == null, { onChange(null) }, Modifier.weight(1f))
        SelectChip(time?.let(::formatTime) ?: "--:--", time != null, { picking = true }, Modifier.weight(1f))
    }
    if (picking) {
        TimePickerDialog(initial = time ?: SuggestedTime, onPick = { onChange(it) }, onDismiss = { picking = false })
    }
}

@Composable
internal fun Label(text: String) {
    Text(text, style = monoStyle(12), color = IsitekiColors.Muted)
}

/** Chip de tipo con su forma dibujada: ■ Cumplir siempre · □ Me gustaría · ✕ Evitar. */
@Composable
internal fun TypeChip(type: HabitType, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val content = if (selected) IsitekiColors.Black else IsitekiColors.Secondary
    Row(
        modifier
            .height(48.dp)
            .background(if (selected) IsitekiColors.White else IsitekiColors.Black)
            .border(BorderWidth, if (selected) IsitekiColors.White else IsitekiColors.Line)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        HabitTypeGlyph(type, size = 10.dp, color = content)
        Spacer(Modifier.width(Spacing.xs))
        Text(type.displayName, style = monoStyle(11), color = content, maxLines = 1)
    }
}

/** Casilla cuadrada de 48 dp con una letra o número (días de la semana, veces por semana). */
@Composable
internal fun SquareToggle(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(48.dp)
            .background(if (on) IsitekiColors.White else IsitekiColors.Black)
            .border(BorderWidth, if (on) IsitekiColors.White else IsitekiColors.Line)
            .clickable(role = Role.Checkbox, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = monoStyle(14), color = if (on) IsitekiColors.Black else IsitekiColors.Secondary)
    }
}

@Composable
internal fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SquareToggle("−", false, Modifier.size(48.dp), onMinus)
        Text(value, style = monoStyle(16), color = IsitekiColors.White, modifier = Modifier.weight(1f).padding(horizontal = Spacing.m))
        SquareToggle("+", false, Modifier.size(48.dp), onPlus)
    }
}

@Composable
internal fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text,
        style = monoStyle(12),
        color = IsitekiColors.Secondary,
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Spacing.m),
    )
}
