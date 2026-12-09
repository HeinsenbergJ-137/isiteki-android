package com.isiteki.app.feature.month

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.rules.CellState
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

@Composable
fun MonthScreen(
    modifier: Modifier = Modifier,
    viewModel: MonthViewModel = viewModel(factory = MonthFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MonthContent(state, viewModel::previousMonth, viewModel::nextMonth, viewModel::selectDay, modifier)
}

@Composable
private fun MonthContent(
    state: MonthUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelectDay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        ScreenHeader(title = "Mes")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            MonthSelector(state.title, state.canGoNext, onPrevious, onNext)
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
            if (!state.loading && state.rows.isEmpty()) {
                SectionLabel("// SIN HÁBITOS ESTE MES", Modifier.padding(Spacing.xl))
            } else {
                Grid(state, onSelectDay)
                Legend()
            }
        }
        state.selected?.let { HudFooter(it) }
    }
}

@Composable
private fun MonthSelector(title: String, canGoNext: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl, vertical = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "‹",
            style = MaterialTheme.typography.headlineSmall,
            color = IsitekiColors.White,
            modifier = Modifier.clickable(role = Role.Button, onClick = onPrevious).padding(horizontal = Spacing.m),
        )
        Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = IsitekiColors.White)
        Text(
            "›",
            style = MaterialTheme.typography.headlineSmall,
            color = if (canGoNext) IsitekiColors.White else IsitekiColors.Line,
            modifier = Modifier.clickable(enabled = canGoNext, role = Role.Button, onClick = onNext).padding(horizontal = Spacing.m),
        )
    }
}

@Composable
private fun Legend() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl, vertical = Spacing.l),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            CellState.DONE to "CUMPLIDO",
            CellState.MISSED to "FALLADO",
            CellState.PENDING to "SIN REG.",
            CellState.NOT_SCHEDULED to "LIBRE",
        ).forEach { (cell, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(12.dp)) { drawCell(cell, Offset.Zero, size.height) }
                Spacer(Modifier.width(Spacing.xs))
                SectionLabel(label)
            }
        }
    }
}

/** Pie estilo HUD con el día seleccionado. */
@Composable
private fun HudFooter(detail: DayDetail) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(IsitekiColors.Surface)
            .border(BorderWidth, IsitekiColors.Line)
            .padding(horizontal = Spacing.xl, vertical = Spacing.m),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SectionLabel("// ${detail.dateLabel}")
            SectionLabel("${detail.doneCount}/${detail.scheduledCount} · SUEÑO ${detail.sleepLabel}")
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            detail.moment ?: "// SIN MOMENTO MEMORABLE",
            style = if (detail.moment != null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelMedium,
            color = if (detail.moment != null) IsitekiColors.White else IsitekiColors.Muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
