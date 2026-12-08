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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** Onboarding en 1 pantalla: nombre, hora de revisión, hábito propio y plantillas de 1 toque. */
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = viewModel(factory = OnboardingFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { if (state.finished) onFinished() }
    OnboardingContent(
        state = state,
        onNameChange = viewModel::setName,
        onShiftReviewTime = viewModel::shiftReviewTime,
        onHabitTitleChange = viewModel::setHabitTitle,
        onAreaSelect = viewModel::setArea,
        onTypeSelect = viewModel::setType,
        onToggleTemplate = viewModel::toggleTemplate,
        onStart = viewModel::start,
        modifier = modifier,
    )
}

@Composable
private fun OnboardingContent(
    state: OnboardingUiState,
    onNameChange: (String) -> Unit,
    onShiftReviewTime: (Int) -> Unit,
    onHabitTitleChange: (String) -> Unit,
    onAreaSelect: (Area) -> Unit,
    onTypeSelect: (HabitType) -> Unit,
    onToggleTemplate: (String) -> Unit,
    onStart: () -> Unit,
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

            Block("// 02 REVISIÓN MATUTINA") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectChip("−", selected = false, onClick = { onShiftReviewTime(-1) })
                    Spacer(Modifier.width(Spacing.l))
                    Text(state.reviewTimeLabel, style = MonoHeadline, color = IsitekiColors.White)
                    Spacer(Modifier.width(Spacing.l))
                    SelectChip("+", selected = false, onClick = { onShiftReviewTime(1) })
                }
            }

            Block("// 03 TU HÁBITO PRINCIPAL (OBLIGATORIO)") {
                IsitekiTextField(value = state.habitTitle, onValueChange = onHabitTitleChange, placeholder = "Ej.: Entrenar 20 min")
                Spacer(Modifier.height(Spacing.m))
                ChipRow(Area.entries, { it.label() }, { it == state.habitArea }, onAreaSelect)
                Spacer(Modifier.height(Spacing.s))
                ChipRow(HabitType.entries, { it.label() }, { it == state.habitType }, onTypeSelect)
            }

            Block("// 04 PLANTILLAS OPCIONALES · 1 TOQUE") {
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
