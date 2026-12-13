package com.isiteki.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.rules.DEFAULT_BIRTH_YEAR
import com.isiteki.app.domain.rules.GOAL_HOURS_MAX
import com.isiteki.app.domain.rules.GOAL_HOURS_MIN
import com.isiteki.app.domain.rules.GOAL_HOURS_STEP
import com.isiteki.app.domain.rules.LIFE_HORIZON_MAX
import com.isiteki.app.domain.rules.LIFE_HORIZON_MIN
import com.isiteki.app.domain.rules.formatThousands
import com.isiteki.app.domain.rules.futureSelfInput
import com.isiteki.app.domain.rules.profileNameInput
import com.isiteki.app.ui.components.AreaGlyph
import com.isiteki.app.ui.components.BirthDatePickerDialog
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.components.TimePickerDialog
import com.isiteki.app.ui.components.ValuePickerDialog
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Qué control está abierto: el mismo que en el onboarding. */
internal sealed interface Editing {
    data object Name : Editing
    data object BirthDate : Editing
    data object Horizon : Editing
    data class Future(val area: Area) : Editing
    data object MorningTime : Editing
    data object EveningTime : Editing
}

/** Eventos de guardado de los controles de [EditingDialog]. */
internal class EditingActions(
    val onName: (String) -> Unit,
    val onBirthDate: (LocalDate) -> Unit,
    val onHorizon: (Int) -> Unit,
    val onFutureSelf: (Area, String, Int) -> Unit,
    val onReviewTime: (LocalTime) -> Unit,
    val onEveningTime: (LocalTime) -> Unit,
)

/** El control abierto ([editing]) de una fila de Ajustes. */
@Composable
internal fun EditingDialog(editing: Editing, state: SettingsUiState, actions: EditingActions, onDismiss: () -> Unit) {
    when (editing) {
        Editing.Name -> TextDialog(state.name, "Tu nombre", KeyboardCapitalization.Words, ::profileNameInput, onDismiss = onDismiss) {
            actions.onName(it)
        }
        Editing.BirthDate -> BirthDatePickerDialog(
            initial = state.birthDate,
            defaultYear = DEFAULT_BIRTH_YEAR,
            today = state.today,
            onPick = actions.onBirthDate,
            onDismiss = onDismiss,
        )
        Editing.Horizon -> ValuePickerDialog(
            values = (LIFE_HORIZON_MIN..LIFE_HORIZON_MAX).toList(),
            selected = state.horizonYears,
            label = { "$it años" },
            onPick = actions.onHorizon,
            onDismiss = onDismiss,
        )
        is Editing.Future -> FutureDialog(
            item = state.futureSelf.first { it.area == editing.area },
            onDismiss = onDismiss,
            onSave = { phrase, goal -> actions.onFutureSelf(editing.area, phrase, goal) },
        )
        Editing.MorningTime -> TimePickerDialog(state.reviewTime, actions.onReviewTime, onDismiss = onDismiss)
        Editing.EveningTime -> TimePickerDialog(state.eveningTime, actions.onEveningTime, onDismiss = onDismiss)
    }
}

// ---- Diálogos ----

@Composable
internal fun DialogButton(text: String, primary: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, shape = RectangleShape) {
        Text(text, style = monoStyle(12), color = if (primary && enabled) IsitekiColors.White else IsitekiColors.Secondary)
    }
}

@Composable
internal fun TextDialog(
    initial: String,
    placeholder: String,
    capitalization: KeyboardCapitalization,
    filter: (String) -> String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = { IsitekiTextField(text, { text = filter(it) }, placeholder, capitalization = capitalization) },
        confirmButton = {
            DialogButton("GUARDAR", primary = true, enabled = text.isNotBlank()) {
                onSave(text)
                onDismiss()
            }
        },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = onDismiss) },
    )
}

/** Frase del yo futuro y su meta en horas: los mismos campos que el paso 2 del onboarding. */
@Composable
internal fun FutureDialog(item: FutureSelf, onDismiss: () -> Unit, onSave: (String, Int) -> Unit) {
    var phrase by remember { mutableStateOf(item.phrase) }
    var goal by remember { mutableIntStateOf(item.goalHours) }
    var pickGoal by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                AreaGlyph(item.area, size = 14.dp)
                Text(item.area.displayName, style = MaterialTheme.typography.titleMedium, color = IsitekiColors.White)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                IsitekiTextField(phrase, { phrase = futureSelfInput(it) }, "Cómo quieres ser dentro de 5 años")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Meta: ${formatThousands(goal)} h", style = monoStyle(12), color = IsitekiColors.Muted)
                    LinkLabel("cambiar", onClick = { pickGoal = true })
                }
            }
        },
        confirmButton = {
            DialogButton("GUARDAR", primary = true) {
                onSave(phrase, goal)
                onDismiss()
            }
        },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = onDismiss) },
    )
    if (pickGoal) {
        ValuePickerDialog(
            values = (GOAL_HOURS_MIN..GOAL_HOURS_MAX step GOAL_HOURS_STEP).toList(),
            selected = goal,
            label = { "${formatThousands(it)} h" },
            onPick = { goal = it },
            onDismiss = { pickGoal = false },
        )
    }
}

@Composable
internal fun ResetDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = {
            Text(
                "¿Borrar todos tus datos, salir de la cuenta y volver a configurar?",
                style = MaterialTheme.typography.bodyLarge,
                color = IsitekiColors.White,
            )
        },
        confirmButton = { DialogButton("BORRAR", primary = true, onClick = onConfirm) },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = onDismiss) },
    )
}
