package com.isiteki.app.feature.character

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.domain.model.Area
import com.isiteki.app.ui.components.ProgressBar
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import com.isiteki.app.ui.twoDigits

// ---- 2.2 Tus horas y 2.3 récords e hitos (D-033) ----

/** Fila de un área: nombre, `NV 04` o `DOMINIO`, la línea de progreso y la barra. Un toque la despliega. */
@Composable
internal fun AreaRow(row: AreaRowUi, onToggle: () -> Unit, onAddPhrase: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = if (row.expanded) "Plegar" else "Desplegar", onClick = onToggle)
            .padding(horizontal = Spacing.xl, vertical = Spacing.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.label,
                style = MaterialTheme.typography.labelMedium,
                color = IsitekiColors.Secondary,
                modifier = Modifier.width(120.dp),
            )
            Text(
                if (row.isMastery) "DOMINIO" else "NV ${twoDigits(row.level)}",
                style = MaterialTheme.typography.labelMedium,
                color = IsitekiColors.White,
                modifier = Modifier.width(72.dp),
            )
            ProgressBar(row.progress, Modifier.weight(1f), height = 2.dp)
        }
        Spacer(Modifier.height(Spacing.xs))
        SectionLabel(row.progressText)
        if (row.expanded) AreaDetail(row, onAddPhrase)
    }
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
}

/** Lo desplegado: la frase, el camino del área, las horas por hábito y los últimos 30 días. */
@Composable
private fun AreaDetail(row: AreaRowUi, onAddPhrase: () -> Unit) {
    Column(Modifier.padding(top = Spacing.m)) {
        if (row.phrase != null) {
            Text(
                "«${row.phrase}»",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = IsitekiColors.Secondary,
            )
        } else {
            Text(
                "Sin frase · añadir ›",
                style = monoStyle(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.clickable(role = Role.Button, onClick = onAddPhrase).padding(vertical = Spacing.s),
            )
        }
        row.towardFuture?.let { DetailLine(it, IsitekiColors.White) }
        row.habits.forEach { DetailLine(it, IsitekiColors.Secondary) }
        DetailLine(row.recent, IsitekiColors.Muted)
    }
}

@Composable
private fun DetailLine(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text, style = monoStyle(12), color = color, modifier = Modifier.padding(top = Spacing.s))
}

/** `TUS HORAS · 186 h en total` y las 4 áreas. */
@Composable
internal fun HoursSection(state: CharacterUiState, onToggleArea: (Area) -> Unit, onAddPhrase: (Area) -> Unit) {
    Text(
        state.hoursTitle,
        style = monoStyle(12),
        color = IsitekiColors.White,
        modifier = Modifier.padding(start = Spacing.xl, end = Spacing.xl, top = Spacing.l, bottom = Spacing.s),
    )
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    state.areas.forEach { row -> AreaRow(row, onToggle = { onToggleArea(row.area) }, onAddPhrase = { onAddPhrase(row.area) }) }
}

/** Récords en una línea mono y `HITOS (5) ›`, plegado, con los hitos celebrados y su fecha. */
@Composable
internal fun RecordsSection(state: CharacterUiState, onToggleMilestones: () -> Unit) {
    Text(
        state.records,
        style = monoStyle(11),
        color = IsitekiColors.Secondary,
        modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.l),
    )
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    Text(
        "HITOS (${state.milestones.size}) ${if (state.milestonesOpen) "▾" else "›"}",
        style = monoStyle(12),
        color = IsitekiColors.White,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggleMilestones)
            .padding(horizontal = Spacing.xl, vertical = Spacing.l),
    )
    if (state.milestonesOpen) {
        state.milestones.forEach { line ->
            Text(
                line,
                style = monoStyle(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.xs),
            )
        }
        if (state.milestones.isEmpty()) SectionLabel("// AÚN SIN HITOS", Modifier.padding(horizontal = Spacing.xl))
    }
}
