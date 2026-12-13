package com.isiteki.app.feature.onboarding

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.rules.DEFAULT_BIRTH_YEAR
import com.isiteki.app.domain.rules.GOAL_HOURS_MAX
import com.isiteki.app.domain.rules.GOAL_HOURS_MIN
import com.isiteki.app.domain.rules.GOAL_HOURS_STEP
import com.isiteki.app.domain.rules.LIFE_HORIZON_MAX
import com.isiteki.app.domain.rules.LIFE_HORIZON_MIN
import com.isiteki.app.domain.rules.formatThousands
import com.isiteki.app.ui.components.AreaGlyph
import com.isiteki.app.ui.components.BirthDatePickerDialog
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.LifeGrid
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.components.SystemWindow
import com.isiteki.app.ui.components.TextWithLink
import com.isiteki.app.ui.components.ValuePickerDialog
import com.isiteki.app.ui.components.rememberReduceMotion
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

// ---- Paso 1 · ¿Quién eres? ----

@Composable
internal fun ColumnScope.IdentityStep(state: OnboardingUiState, vm: OnboardingViewModel, onOpenBackup: (() -> Unit)? = null) {
    var pickDate by remember { mutableStateOf(false) }
    var pickHorizon by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (state.name.isEmpty()) focus.requestFocus() }

    StepTitle("¿Quién eres?")
    FieldLabel("Tu nombre")
    IsitekiTextField(
        value = state.name,
        onValueChange = vm::setName,
        placeholder = "Tu nombre",
        capitalization = KeyboardCapitalization.Words,
        modifier = Modifier.focusRequester(focus),
    )
    FieldLabel("Fecha de nacimiento")
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .border(BorderWidth, IsitekiColors.Line)
            .clickable(role = Role.Button) { pickDate = true }
            .padding(horizontal = Spacing.l),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            state.birthLabel ?: "DD/MM/AAAA",
            style = MaterialTheme.typography.bodyLarge,
            color = if (state.birthLabel == null) IsitekiColors.Muted else IsitekiColors.White,
        )
    }

    state.lifeWeek?.let { week ->
        SystemWindow(Modifier.fillMaxWidth(), label = "VIDA") {
            // Contador que sube de 0 al número en 800 ms.
            var target by remember { mutableIntStateOf(0) }
            LaunchedEffect(week) { target = week }
            val shown by animateIntAsState(target, tween(if (rememberReduceMotion()) 0 else 800), label = "semana")
            Text(
                "SEMANA ${formatThousands(shown)} DE ${formatThousands(state.totalWeeks)}",
                style = monoStyle(32),
                color = IsitekiColors.White,
            )
            Spacer(Modifier.height(Spacing.s))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Tu horizonte: ${state.horizonYears} años.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = IsitekiColors.Secondary,
                )
                LinkLabel("cambiar", onClick = { pickHorizon = true })
            }
            Spacer(Modifier.height(Spacing.m))
            LifeGrid(currentWeek = week, years = state.horizonYears)
        }
    }

    // Quien ya tenía Isiteki (otro móvil o la compilación anterior) restaura su copia (D-046).
    onOpenBackup?.let { TextWithLink("¿Ya tienes una copia?", "RESTAURAR", onClick = it) }

    if (pickDate) {
        BirthDatePickerDialog(
            initial = state.birthDate,
            defaultYear = DEFAULT_BIRTH_YEAR,
            today = state.today,
            onPick = vm::setBirthDate,
            onDismiss = { pickDate = false },
        )
    }
    if (pickHorizon) {
        ValuePickerDialog(
            values = (LIFE_HORIZON_MIN..LIFE_HORIZON_MAX).toList(),
            selected = state.horizonYears,
            label = { "$it años" },
            onPick = vm::setLifeHorizon,
            onDismiss = { pickHorizon = false },
        )
    }
}

// ---- Paso 2 · Tu yo futuro ----

@Composable
internal fun ColumnScope.FutureSelfStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    var pickGoalFor by remember { mutableStateOf<Area?>(null) }
    StepTitle("Tu yo futuro", "Cómo quieres ser dentro de 5 años. Una línea por área.")
    SystemWindow(Modifier.fillMaxWidth(), label = "YO FUTURO") {
        state.futureSelf.forEachIndexed { i, item ->
            if (i > 0) Spacer(Modifier.height(Spacing.l))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                AreaGlyph(item.area, size = 14.dp)
                Text(item.area.displayName, style = MaterialTheme.typography.titleMedium, color = IsitekiColors.White)
            }
            Spacer(Modifier.height(Spacing.s))
            IsitekiTextField(value = item.phrase, onValueChange = { vm.setPhrase(item.area, it) }, placeholder = item.placeholder)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Meta: ${formatThousands(item.goalHours)} h", style = monoStyle(12), color = IsitekiColors.Muted)
                LinkLabel("cambiar", onClick = { pickGoalFor = item.area })
            }
        }
    }
    pickGoalFor?.let { area ->
        ValuePickerDialog(
            values = (GOAL_HOURS_MIN..GOAL_HOURS_MAX step GOAL_HOURS_STEP).toList(),
            selected = state.futureSelf.first { it.area == area }.goalHours,
            label = { "${formatThousands(it)} h" },
            onPick = { vm.setGoal(area, it) },
            onDismiss = { pickGoalFor = null },
        )
    }
}
