package com.isiteki.app.ui.components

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HABIT_MINUTES_MAX
import com.isiteki.app.domain.rules.HABIT_MINUTES_MIN
import com.isiteki.app.domain.rules.HABIT_MINUTES_STEP
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitDraftError
import com.isiteki.app.domain.rules.SIZE_LARGE_MINUTES
import com.isiteki.app.domain.rules.SIZE_MEDIUM_MINUTES
import com.isiteki.app.domain.rules.SIZE_SMALL_MINUTES
import com.isiteki.app.domain.rules.TIMES_PER_WEEK_MAX
import com.isiteki.app.domain.rules.TIMES_PER_WEEK_MIN
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.DayOfWeek

private val Sizes = listOf(SIZE_SMALL_MINUTES, SIZE_MEDIUM_MINUTES, SIZE_LARGE_MINUTES)
private val WeekLetters = listOf(
    DayOfWeek.MONDAY to "L",
    DayOfWeek.TUESDAY to "M",
    DayOfWeek.WEDNESDAY to "X",
    DayOfWeek.THURSDAY to "J",
    DayOfWeek.FRIDAY to "V",
    DayOfWeek.SATURDAY to "S",
    DayOfWeek.SUNDAY to "D",
)

/**
 * Estado de la hoja de añadir o editar hábito (Fase 3, §3.7). La usan Hoy, el onboarding y Ajustes.
 *
 * @param habitId `null` al añadir uno nuevo.
 * @param canArchive muestra ARCHIVAR (no en el onboarding, donde basta con desmarcarlo).
 */
data class EditorUi(
    val habitId: String?,
    val draft: HabitDraft,
    val errors: Set<HabitDraftError>,
    /** Pide confirmación para archivar (diálogo de una línea). */
    val confirmArchive: Boolean = false,
    /** Guardando: el botón se apaga hasta que termine. */
    val saving: Boolean = false,
    val canArchive: Boolean = habitId != null,
) {
    val canSave: Boolean get() = errors.isEmpty() && !saving
    val isNew: Boolean get() = habitId == null
}

/** Hoja de añadir o editar hábito: una sola pantalla, sin pasos (Fase 3, §3.7). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitEditorSheet(
    editor: EditorUi,
    onChange: (HabitDraft) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    onAskArchive: () -> Unit = {},
    onCancelArchive: () -> Unit = {},
    onConfirmArchive: () -> Unit = {},
) {
    val draft = editor.draft
    val focus = remember { FocusRequester() }
    // «Otro» se muestra si el valor no es uno de los tamaños rápidos o si el usuario lo eligió.
    var otherValue by remember(editor.habitId) { mutableStateOf(draft.minutes !in Sizes) }
    LaunchedEffect(editor.habitId) { if (editor.isNew) focus.requestFocus() }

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
                .imePadding()
                .padding(horizontal = 20.dp, vertical = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Label("Nombre")
            IsitekiTextField(
                value = draft.name,
                onValueChange = { onChange(draft.copy(name = it)) },
                placeholder = "Entrenar",
                modifier = Modifier.focusRequester(focus),
            )

            Label("Área")
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Area.entries.forEach { area ->
                    SelectChip(area.displayName, draft.area == area, { onChange(draft.copy(area = area)) }, Modifier.weight(1f))
                }
            }

            Label("Tipo")
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                HabitType.entries.forEach { type ->
                    TypeChip(type, draft.type == type, { onChange(draft.copy(type = type)) }, Modifier.weight(1f))
                }
            }

            Label("Valor")
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Sizes.forEach { minutes ->
                    SelectChip("$minutes min", !otherValue && draft.minutes == minutes, {
                        otherValue = false
                        onChange(draft.copy(minutes = minutes))
                    }, Modifier.weight(1f))
                }
                SelectChip("Otro", otherValue, { otherValue = true }, Modifier.weight(1f))
            }
            if (otherValue) {
                Stepper(
                    value = formatDuration(draft.minutes.toLong()),
                    onMinus = { onChange(draft.copy(minutes = (draft.minutes - HABIT_MINUTES_STEP).coerceAtLeast(HABIT_MINUTES_MIN))) },
                    onPlus = { onChange(draft.copy(minutes = (draft.minutes + HABIT_MINUTES_STEP).coerceAtMost(HABIT_MINUTES_MAX))) },
                )
            }

            Label("Cuándo")
            when (val cadence = draft.cadence) {
                is Cadence.Days -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        WeekLetters.forEach { (day, letter) ->
                            val on = day in cadence.days
                            SquareToggle(letter, on, Modifier.weight(1f)) {
                                onChange(draft.copy(cadence = Cadence.Days(if (on) cadence.days - day else cadence.days + day)))
                            }
                        }
                    }
                    LinkText("o N veces por semana") { onChange(draft.copy(cadence = Cadence.TimesPerWeek(2))) }
                }
                is Cadence.TimesPerWeek -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        (TIMES_PER_WEEK_MIN..TIMES_PER_WEEK_MAX).forEach { n ->
                            SquareToggle(n.toString(), cadence.times == n, Modifier.weight(1f)) {
                                onChange(draft.copy(cadence = Cadence.TimesPerWeek(n)))
                            }
                        }
                    }
                    Text("veces por semana", style = monoStyle(12), color = IsitekiColors.Muted)
                    LinkText("o días fijos") { onChange(draft.copy(cadence = EVERY_DAY)) }
                }
            }

            Spacer(Modifier.height(Spacing.s))
            if (HabitDraftError.DUPLICATE_NAME in editor.errors) {
                Text("[Ya tienes un hábito con ese nombre.]", style = monoStyle(12), color = IsitekiColors.White)
            }
            PrimaryButton("GUARDAR", onClick = onSave, enabled = editor.canSave)
            if (editor.canArchive) {
                LinkText("ARCHIVAR", Modifier.align(Alignment.CenterHorizontally), onAskArchive)
            }
        }
    }

    if (editor.confirmArchive) {
        AlertDialog(
            onDismissRequest = onCancelArchive,
            shape = RectangleShape,
            containerColor = IsitekiColors.Surface,
            text = {
                Text(
                    "¿Archivar «${draft.name}»? Sus horas se quedan.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = IsitekiColors.White,
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmArchive, shape = RectangleShape) {
                    Text("ARCHIVAR", style = monoStyle(12), color = IsitekiColors.White)
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelArchive, shape = RectangleShape) {
                    Text("CANCELAR", style = monoStyle(12), color = IsitekiColors.Secondary)
                }
            },
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = monoStyle(12), color = IsitekiColors.Muted)
}

/** Chip de tipo con su forma dibujada: ■ Cumplir siempre · □ Me gustaría · ✕ Evitar. */
@Composable
private fun TypeChip(type: HabitType, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
private fun SquareToggle(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
private fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SquareToggle("−", false, Modifier.size(48.dp), onMinus)
        Text(value, style = monoStyle(16), color = IsitekiColors.White, modifier = Modifier.weight(1f).padding(horizontal = Spacing.m))
        SquareToggle("+", false, Modifier.size(48.dp), onPlus)
    }
}

@Composable
private fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text,
        style = monoStyle(12),
        color = IsitekiColors.Secondary,
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Spacing.m),
    )
}
