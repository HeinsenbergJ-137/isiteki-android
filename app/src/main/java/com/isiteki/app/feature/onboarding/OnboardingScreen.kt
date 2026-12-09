package com.isiteki.app.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.SYSTEM_TAG
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.components.SelectChip
import com.isiteki.app.ui.label
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.MonoHeadline
import com.isiteki.app.ui.theme.Spacing
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toKotlinLocalDate

/** Onboarding en 1 pantalla: nombre, hora de revisión, hábito propio y plantillas de 1 toque. */
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    /** Solo en debug: abre Ajustes > DEPURACIÓN. */
    onOpenDebug: (() -> Unit)? = null,
    viewModel: OnboardingViewModel = viewModel(factory = OnboardingFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { if (state.finished) onFinished() }
    OnboardingContent(
        state = state,
        onNameChange = viewModel::setName,
        onShiftReviewTime = viewModel::shiftReviewTime,
        onBirthDate = viewModel::setBirthDate,
        onHabitTitleChange = viewModel::setHabitTitle,
        onAreaSelect = viewModel::setArea,
        onTypeSelect = viewModel::setType,
        onToggleTemplate = viewModel::toggleTemplate,
        onStart = viewModel::start,
        onOpenDebug = onOpenDebug,
        modifier = modifier,
    )
}

@Composable
private fun OnboardingContent(
    state: OnboardingUiState,
    onNameChange: (String) -> Unit,
    onShiftReviewTime: (Int) -> Unit,
    onBirthDate: (LocalDate?) -> Unit,
    onHabitTitleChange: (String) -> Unit,
    onAreaSelect: (Area) -> Unit,
    onTypeSelect: (HabitType) -> Unit,
    onToggleTemplate: (String) -> Unit,
    onStart: () -> Unit,
    onOpenDebug: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(IsitekiColors.Black)
            .imePadding(),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl),
        ) {
            Spacer(Modifier.height(Spacing.xl))
            if (onOpenDebug != null) {
                Text(
                    "DEPURACIÓN ›",
                    style = MaterialTheme.typography.labelMedium,
                    color = IsitekiColors.Muted,
                    modifier = Modifier
                        .align(Alignment.End)
                        .clickable(role = Role.Button, onClick = onOpenDebug)
                        .padding(vertical = Spacing.s),
                )
            }
            Text("ISITEKI", style = MaterialTheme.typography.displayMedium, color = IsitekiColors.White)
            Spacer(Modifier.height(Spacing.xs))
            SectionLabel(SYSTEM_TAG)
            Spacer(Modifier.height(Spacing.l))
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)

            Block("// 01 OPERADOR") {
                IsitekiTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    placeholder = "Tu nombre",
                    capitalization = KeyboardCapitalization.Words,
                )
            }

            Block("// 02 FECHA DE NACIMIENTO (OPCIONAL)") {
                BirthDateField(state.birthDateLabel, onBirthDate)
            }

            Block("// 03 REVISIÓN MATUTINA") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectChip("−", selected = false, onClick = { onShiftReviewTime(-1) })
                    Spacer(Modifier.width(Spacing.l))
                    Text(state.reviewTimeLabel, style = MonoHeadline, color = IsitekiColors.White)
                    Spacer(Modifier.width(Spacing.l))
                    SelectChip("+", selected = false, onClick = { onShiftReviewTime(1) })
                }
            }

            Block("// 04 TU HÁBITO PRINCIPAL (OBLIGATORIO)") {
                IsitekiTextField(value = state.habitTitle, onValueChange = onHabitTitleChange, placeholder = "Ej.: Entrenar 20 min")
                Spacer(Modifier.height(Spacing.m))
                ChipRow(Area.entries, { it.label() }, { it == state.habitArea }, onAreaSelect)
                Spacer(Modifier.height(Spacing.s))
                ChipRow(HabitType.entries, { it.label() }, { it == state.habitType }, onTypeSelect)
            }

            Block("// 05 PLANTILLAS OPCIONALES · 1 TOQUE") {
                state.templates.forEach { t -> TemplateRow(t, onClick = { onToggleTemplate(t.key) }) }
            }

            Spacer(Modifier.height(Spacing.l))
        }
        // Botón fijo abajo: siempre a 1 toque, sin desplazarse por las plantillas (< 30 s).
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        Column(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.m)) {
            state.error?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = IsitekiColors.White)
                Spacer(Modifier.height(Spacing.s))
            }
            PrimaryButton(
                text = if (state.saving) "INICIANDO…" else "INICIAR SISTEMA",
                onClick = onStart,
                enabled = state.canStart && !state.saving,
            )
        }
    }
}

@Composable
private fun TemplateRow(t: TemplateItem, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = t.enabled, role = Role.Checkbox, onClick = onClick)
            .padding(vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HabitTypeGlyph(t.type, color = if (t.enabled) IsitekiColors.White else IsitekiColors.Muted)
        Spacer(Modifier.width(Spacing.m))
        Column(Modifier.weight(1f)) {
            Text(
                t.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (t.selected) {
                    IsitekiColors.White
                } else if (t.enabled) {
                    IsitekiColors.Secondary
                } else {
                    IsitekiColors.Muted
                },
            )
            SectionLabel("${t.areaLabel} · ${t.type.label()}")
        }
        DoneBox(t.selected, size = 20.dp)
    }
}

/**
 * Fecha de nacimiento opcional: un toque abre el selector (modo escribir, sin formas redondas) y
 * «QUITAR» la deja vacía. Sin ella, Hoy no muestra la semana de vida.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthDateField(label: String?, onPick: (LocalDate?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectChip(label ?: "Elegir fecha", selected = label != null, onClick = { open = true })
        if (label != null) {
            Spacer(Modifier.width(Spacing.m))
            SelectChip("QUITAR", selected = false, onClick = { onPick(null) })
        }
    }
    if (open) {
        val pickerState = rememberDatePickerState(initialDisplayMode = DisplayMode.Input)
        DatePickerDialog(
            onDismissRequest = { open = false },
            shape = RectangleShape,
            colors = DatePickerDefaults.colors(containerColor = IsitekiColors.Surface),
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { onPick(utcMillisToDate(it)) }
                        open = false
                    },
                    shape = RectangleShape,
                ) { Text("ACEPTAR", color = IsitekiColors.White) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }, shape = RectangleShape) { Text("CANCELAR", color = IsitekiColors.Secondary) }
            },
        ) {
            DatePicker(
                state = pickerState,
                showModeToggle = false,
                title = null,
                colors = DatePickerDefaults.colors(containerColor = IsitekiColors.Surface),
            )
        }
    }
}

/** El selector devuelve la medianoche UTC del día elegido. */
private fun utcMillisToDate(millis: Long): LocalDate =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate().toKotlinLocalDate()

@Composable
private fun Block(label: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(Spacing.xl))
    SectionLabel(label)
    Spacer(Modifier.height(Spacing.s))
    content()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(options: List<T>, label: (T) -> String, isSelected: (T) -> Boolean, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        options.forEach { option ->
            SelectChip(label(option), selected = isSelected(option), onClick = { onSelect(option) })
        }
    }
}
