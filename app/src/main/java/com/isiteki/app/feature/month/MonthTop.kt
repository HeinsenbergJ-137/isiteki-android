package com.isiteki.app.feature.month

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.sp
import com.isiteki.app.domain.rules.mantraInput
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

internal val SideMargin = 20.dp
private val LabelWidth = 72.dp

/** Pestañas de texto `MES · VIDA`, como las de Hoy: la activa en blanco con una línea de 2 dp. */
@Composable
internal fun MonthTabs(selected: MonthTab, onSelect: (MonthTab) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = SideMargin - Spacing.m)) {
            listOf(MonthTab.MONTH to "MES", MonthTab.LIFE to "VIDA").forEach { (tab, label) ->
                val active = tab == selected
                Column(Modifier.clickable(role = Role.Tab) { onSelect(tab) }.padding(horizontal = Spacing.m)) {
                    Text(
                        label,
                        style = monoStyle(13),
                        color = if (active) IsitekiColors.White else IsitekiColors.Muted,
                        modifier = Modifier.padding(top = Spacing.m, bottom = Spacing.s),
                    )
                    Box(
                        Modifier
                            .width(if (tab == MonthTab.MONTH) 28.dp else 36.dp)
                            .height(2.dp)
                            .background(if (active) IsitekiColors.White else IsitekiColors.Black),
                    )
                }
            }
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

/** Navegación del mes, `PREPARA ENERO ›`, mantra y tres objetivos. */
internal fun LazyListScope.monthTop(state: MonthUiState, actions: MonthActions) {
    item(key = "nav") { MonthSelector(state.title, state.canGoNext, actions.onPrevious, actions.onNext) }
    val prepare = state.prepare
    if (state.prepareLabel != null && prepare != null) {
        item(key = "prepare") {
            Text(
                state.prepareLabel,
                style = monoStyle(12),
                color = IsitekiColors.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { actions.onPrepare(prepare) }
                    .padding(horizontal = SideMargin, vertical = Spacing.s),
            )
        }
    }
    if (state.mantra != null || state.mantraEditable) {
        val month = state.month
        item(key = "mantra-$month") { MantraRow(state.mantra, state.mantraEditable) { month?.let { m -> actions.onMantra(m, it) } } }
    }
    state.reflection?.let { line ->
        item(key = "reflection") {
            Text(
                line,
                style = monoStyle(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.padding(start = SideMargin + LabelWidth, end = SideMargin, bottom = Spacing.s),
            )
        }
    }
    if (state.lead != null || state.leadEditable) {
        item(key = "lead") { LeadRow(state.lead?.title, state.leadEditable, actions.onOpenLead) }
    }
    items(state.goals, key = { "goal-${it.slot}" }) { goal ->
        GoalRow(goal, state.goalsEditable) { actions.onGoal(goal.slot) }
    }
}

@Composable
private fun MonthSelector(title: String, canGoNext: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SideMargin - Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "<",
            style = monoStyle(16),
            color = IsitekiColors.White,
            modifier = Modifier.clickable(role = Role.Button, onClick = onPrevious).padding(Spacing.m),
        )
        Text(title, style = MaterialTheme.typography.labelLarge, color = IsitekiColors.White)
        Text(
            ">",
            style = monoStyle(16),
            color = if (canGoNext) IsitekiColors.White else IsitekiColors.Line,
            modifier = Modifier.clickable(enabled = canGoNext, role = Role.Button, onClick = onNext).padding(Spacing.m),
        )
    }
}

/** `MANTRA   Una cosa a la vez.` Tocarlo lo edita (solo el mes en curso); se guarda al salir. */
@Composable
private fun MantraRow(mantra: String?, editable: Boolean, onSave: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = editable && !editing, role = Role.Button) { editing = true }
            .padding(horizontal = SideMargin, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("MANTRA", style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.width(LabelWidth))
        val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp)
        when {
            editing -> InlineLineField(
                initial = mantra.orEmpty(),
                limit = ::mantraInput,
                style = style,
                placeholder = "Una cosa a la vez.",
                autoFocus = true,
                onSave = {
                    editing = false
                    onSave(it)
                },
                modifier = Modifier.weight(1f),
            )
            mantra != null -> Text(mantra, style = style, color = IsitekiColors.White)
            else -> Text("Escribe el de este mes ›", style = style, color = IsitekiColors.Muted)
        }
    }
}

/** `PROTAGONISTA   Entrenar ›` (D-039). Tocarlo abre la lista (solo el mes en curso). */
@Composable
private fun LeadRow(title: String?, editable: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = editable, role = Role.Button, onClick = onOpen)
            .padding(horizontal = SideMargin, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("PROTAG.", style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.width(LabelWidth))
        val text = title?.let { if (editable) "$it ›" else it } ?: "Elige uno (opcional) ›"
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (title != null) IsitekiColors.White else IsitekiColors.Muted)
    }
}

/** `1  16 bloques de estudio…` con su cuadrado: relleno blanco si se logró. */
@Composable
private fun GoalRow(goal: MonthGoalUi, editable: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = editable, role = Role.Checkbox, onClick = onToggle)
            .padding(horizontal = SideMargin, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Box(
            Modifier
                .size(14.dp)
                .border(BorderWidth, if (editable) IsitekiColors.White else IsitekiColors.Secondary)
                .background(if (goal.done) IsitekiColors.White else IsitekiColors.Black),
        )
        Text(goal.number, style = monoStyle(12), color = IsitekiColors.Muted)
        Text(
            goal.text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (goal.done) IsitekiColors.Secondary else IsitekiColors.White,
        )
    }
}
