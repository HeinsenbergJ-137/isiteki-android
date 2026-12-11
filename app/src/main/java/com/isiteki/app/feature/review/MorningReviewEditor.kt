package com.isiteki.app.feature.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.MOOD_MAX
import com.isiteki.app.domain.rules.MOOD_MIN
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.components.SelectChip
import com.isiteki.app.ui.label
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

private val QuickSleep = listOf(5f, 6f, 7f, 8f, 9f)

/** Callbacks del editor de la revisión; agrupados para no arrastrar cinco lambdas por cada nivel. */
internal class EditorActions(
    val onToggle: (String) -> Unit,
    val onSetSleep: (Float) -> Unit,
    val onAdjustSleep: (Float) -> Unit,
    val onMomentChange: (String) -> Unit,
    val onSetMood: (Int) -> Unit,
)

/** Editor de la revisión: ánimo, misiones de ayer, sueño y lo mejor del día. */
@Composable
internal fun Editor(state: ReviewUiState, actions: EditorActions) {
    MoodRow(state.mood, actions.onSetMood)
    Spacer(Modifier.height(Spacing.xl))
    MissionsSection(state.items, actions.onToggle)
    Spacer(Modifier.height(Spacing.xl))
    SleepSection(state, actions)
    Spacer(Modifier.height(Spacing.xl))
    SectionLabel("// 03 LO MEJOR DEL DÍA (1 LÍNEA, OPCIONAL)")
    Spacer(Modifier.height(Spacing.s))
    IsitekiTextField(value = state.moment, onValueChange = actions.onMomentChange, placeholder = "Lo mejor de ayer")

    Spacer(Modifier.height(Spacing.xl))
}

@Composable
private fun MissionsSection(items: List<ReviewItem>, onToggle: (String) -> Unit) {
    SectionLabel("// 01 MISIONES DE AYER")
    Spacer(Modifier.height(Spacing.s))
    if (items.isEmpty()) {
        SectionLabel("// SIN MISIONES PROGRAMADAS AYER")
    }
    items.forEach { item ->
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Checkbox) { onToggle(item.id) }
                .padding(vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HabitTypeGlyph(item.type, color = if (item.done) IsitekiColors.White else IsitekiColors.Secondary)
            Spacer(Modifier.width(Spacing.l))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (item.done) IsitekiColors.White else IsitekiColors.Secondary,
                )
                SectionLabel("${item.areaLabel} · ${item.type.label()}")
            }
            DoneBox(item.done)
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

@Composable
private fun SleepSection(state: ReviewUiState, actions: EditorActions) {
    SectionLabel("// 02 HORAS DE SUEÑO (OPCIONAL)")
    Spacer(Modifier.height(Spacing.s))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        QuickSleep.forEach { h ->
            SelectChip("${h.toInt()}", selected = state.sleepHours == h, onClick = { actions.onSetSleep(h) })
        }
    }
    Spacer(Modifier.height(Spacing.s))
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectChip("−0.5", selected = false, onClick = { actions.onAdjustSleep(-0.5f) })
        Spacer(Modifier.width(Spacing.l))
        Text(
            state.sleepLabel,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MaterialTheme.typography.labelLarge.fontFamily),
            color = IsitekiColors.White,
        )
        Spacer(Modifier.width(Spacing.l))
        SelectChip("+0.5", selected = false, onClick = { actions.onAdjustSleep(0.5f) })
    }
}

/**
 * `¿Cómo estás hoy?` (D-035), obligatorio para confirmar: 5 cuadrados de 44 dp (`1` a `5`, sin esquinas
 * redondeadas) con `fatal` y `genial` bajo el 1 y el 5. Un toque elige (relleno blanco).
 */
@Composable
private fun MoodRow(mood: Int?, onSetMood: (Int) -> Unit) {
    Spacer(Modifier.height(Spacing.xl))
    Text("¿Cómo estás hoy?", style = MaterialTheme.typography.titleMedium, color = IsitekiColors.White)
    Spacer(Modifier.height(Spacing.m))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        (MOOD_MIN..MOOD_MAX).forEach { value ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MoodSquare(value, selected = mood == value, onClick = { onSetMood(value) })
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    when (value) {
                        MOOD_MIN -> "fatal"
                        MOOD_MAX -> "genial"
                        else -> ""
                    },
                    style = monoStyle(11),
                    color = IsitekiColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun MoodSquare(value: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .background(if (selected) IsitekiColors.White else IsitekiColors.Black)
            .border(BorderWidth, if (selected) IsitekiColors.White else IsitekiColors.Secondary)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("$value", style = monoStyle(14), color = if (selected) IsitekiColors.Black else IsitekiColors.White)
    }
}
