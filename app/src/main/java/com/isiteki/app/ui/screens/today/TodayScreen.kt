package com.isiteki.app.ui.screens.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.ui.AppViewModelProvider
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.ProgressBar
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.label
import com.isiteki.app.ui.statusLabel
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.twoDigits
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate

@Composable
fun TodayScreen(
    onOpenReview: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TodayViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(3_000)
            viewModel.dismissNotice()
        }
    }
    TodayContent(
        state = state,
        onToggle = viewModel::toggle,
        // La fecha objetivo se fija aquí, al abrir, con el reloj actual.
        onOpenReview = { onOpenReview(viewModel.reviewTarget()) },
        modifier = modifier,
    )
}

@Composable
private fun TodayContent(
    state: TodayUiState,
    onToggle: (String) -> Unit,
    onOpenReview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    LazyColumn(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        item { ScreenHeader(title = "Hoy") }
        item { Hud(state) }
        if (state.reviewAvailable) {
            item { ReviewBanner(onOpenReview) }
        }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl, vertical = Spacing.m),
            ) {
                SectionLabel("// ${state.dateLabel}")
                SectionLabel("HOY ${statusLabel(state.todayStatus)} · AYER ${statusLabel(state.yesterdayStatus)}")
            }
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        }
        if (!state.loading && state.habits.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(Spacing.xxl), contentAlignment = Alignment.Center) {
                    SectionLabel("// SIN MISIONES PROGRAMADAS HOY")
                }
            }
        }
        items(state.habits, key = { it.id }) { habit ->
            HabitRow(habit) {
                haptic.performHapticFeedback(if (habit.done) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                onToggle(habit.id)
            }
        }
        item { Legend() }
        state.notice?.let { notice ->
            item { SectionLabel(notice, Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.s)) }
        }
    }
}

@Composable
private fun Hud(state: TodayUiState) {
    Column(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.l)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            HudValue("NIVEL", twoDigits(state.level))
            HudValue("RACHA", twoDigits(state.streak))
            HudValue("ESCUDO", if (state.shieldAvailable) "■" else "□")
            HudValue("HOY", "+${state.xpToday}")
        }
        Spacer(Modifier.height(Spacing.m))
        ProgressBar(state.levelProgress)
        Spacer(Modifier.height(Spacing.xs))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SectionLabel("XP ${state.xpIntoLevel}/${state.xpForNext}")
            SectionLabel("MEJOR RACHA ${twoDigits(state.bestStreak)}")
        }
    }
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
}

@Composable
private fun HudValue(label: String, value: String) {
    Column {
        Text(
            value,
            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = MaterialTheme.typography.labelLarge.fontFamily),
            color = IsitekiColors.White,
        )
        SectionLabel(label)
    }
}

@Composable
private fun ReviewBanner(onOpenReview: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl, vertical = Spacing.m)
            .border(BorderWidth, IsitekiColors.White)
            .clickable(role = Role.Button, onClick = onOpenReview)
            .padding(Spacing.l),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("REVISIÓN DE AYER", style = MaterialTheme.typography.labelLarge, color = IsitekiColors.White)
            SectionLabel("// CORRIGE, SUEÑO Y MOMENTO · < 30 S")
        }
        Text("→", style = MaterialTheme.typography.labelLarge, color = IsitekiColors.White)
    }
}

@Composable
private fun HabitRow(habit: TodayHabit, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = "${habit.title}, ${if (habit.done) "cumplido" else "pendiente"}" }
            .padding(horizontal = Spacing.xl, vertical = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HabitTypeGlyph(habit.type, color = if (habit.done) IsitekiColors.White else IsitekiColors.Secondary)
        Spacer(Modifier.width(Spacing.l))
        Column(Modifier.weight(1f)) {
            Text(
                habit.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (habit.done) IsitekiColors.White else IsitekiColors.Secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            SectionLabel("${habit.areaLabel} · ${habit.type.label()}")
        }
        Spacer(Modifier.width(Spacing.m))
        Text(
            "+${habit.xp}",
            style = MaterialTheme.typography.labelMedium,
            color = if (habit.done) IsitekiColors.White else IsitekiColors.Muted,
        )
        Spacer(Modifier.width(Spacing.m))
        DoneBox(habit.done)
    }
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
}

@Composable
private fun Legend() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl, vertical = Spacing.l),
        horizontalArrangement = Arrangement.spacedBy(Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HabitType.entries.forEach { type ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                HabitTypeGlyph(type, color = IsitekiColors.Muted)
                Spacer(Modifier.width(Spacing.xs))
                SectionLabel(type.label())
            }
        }
    }
}
