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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.domain.rules.mantraInput
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

internal val SideMargin = 20.dp

/** Pestañas de texto `SEMANA · MES · HÁBITOS · VIDA`: la activa en blanco con una línea de 2 dp. */
@Composable
internal fun MonthTabs(selected: MonthTab, onSelect: (MonthTab) -> Unit) {
    val tabs = listOf(MonthTab.WEEK to "SEMANA", MonthTab.MONTH to "MES", MonthTab.HABITS to "HÁBITOS", MonthTab.LIFE to "VIDA")
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = SideMargin - Spacing.m)) {
            tabs.forEach { (tab, label) ->
                val active = tab == selected
                Column(
                    Modifier
                        .heightIn(min = 44.dp)
                        // `selectable`: TalkBack dice cuál es la pestaña activa.
                        .selectable(selected = active, role = Role.Tab) { onSelect(tab) }
                        .padding(horizontal = Spacing.m),
                ) {
                    Text(
                        label,
                        style = monoStyle(13),
                        color = if (active) IsitekiColors.White else IsitekiColors.Muted,
                        modifier = Modifier.padding(top = Spacing.m, bottom = Spacing.s),
                    )
                    Box(
                        Modifier
                            .width((label.length * 8).dp)
                            .height(2.dp)
                            .background(if (active) IsitekiColors.White else IsitekiColors.Black),
                    )
                }
            }
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

/** `‹ DICIEMBRE 2026 ›` o `‹ SEMANA 7–13 DIC ›`, con flechas de al menos 44 dp. */
@Composable
internal fun PeriodSelector(title: String, canGoPrevious: Boolean, canGoNext: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SideMargin - Spacing.m, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Arrow("‹", "Anterior", canGoPrevious, onPrevious)
        Text(title, style = MaterialTheme.typography.labelLarge, color = IsitekiColors.White)
        Arrow("›", "Siguiente", canGoNext, onNext)
    }
}

@Composable
private fun Arrow(text: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = monoStyle(18), color = if (enabled) IsitekiColors.White else IsitekiColors.Line)
    }
}

/** `PREPARA ENERO ›` (del 25 al 7 y sin preparar). */
@Composable
internal fun PrepareBanner(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = monoStyle(12),
        color = IsitekiColors.White,
        modifier = Modifier
            .padding(horizontal = SideMargin, vertical = Spacing.s)
            .fillMaxWidth()
            .border(BorderWidth, IsitekiColors.White)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.m, vertical = Spacing.m),
    )
}

/**
 * PLAN DEL MES: el mantra entre comillas y los 3 objetivos con su casilla; `EDITAR ›` abre el mantra.
 * Sin mantra ni objetivos, una sola línea `Escribe el plan de este mes ›` (solo el mes en curso).
 */
internal fun LazyListScope.planSection(state: MonthUiState, actions: MonthActions) {
    val month = state.month ?: return
    val empty = state.mantra == null && state.goals.isEmpty()
    if (empty && !state.mantraEditable) return
    item(key = "plan-title") {
        SectionTitle(
            "PLAN DEL MES",
            if (state.mantraEditable &&
                !empty
            ) {
                "EDITAR ›"
            } else {
                null
            },
            actions.onEditMantra,
        )
    }
    item(key = "plan-mantra-$month") {
        when {
            state.editingMantra -> InlineLineField(
                initial = state.mantra.orEmpty(),
                limit = ::mantraInput,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
                placeholder = "Una cosa a la vez.",
                autoFocus = true,
                onSave = { actions.onMantra(month, it) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.s),
            )
            state.mantra != null -> Text(
                "«${state.mantra}»",
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
                color = IsitekiColors.White,
                modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.s),
            )
            empty -> Text(
                "Escribe el plan de este mes ›",
                style = MaterialTheme.typography.bodyMedium,
                color = IsitekiColors.Muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClick = actions.onEditMantra)
                    .padding(horizontal = SideMargin, vertical = Spacing.m),
            )
        }
    }
    items(state.goals, key = { "goal-${it.slot}" }) { goal ->
        GoalRow(goal, state.goalsEditable) { actions.onGoal(goal.slot) }
    }
}

/** `1  16 bloques de estudio…` con su cuadrado: relleno blanco si se logró. */
@Composable
private fun GoalRow(goal: MonthGoalUi, editable: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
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

/** Título de sección en mono gris, con un enlace opcional a la derecha (`EDITAR ›`, `VER TODAS ›`). */
@Composable
internal fun SectionTitle(text: String, link: String? = null, onLink: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = SideMargin, end = SideMargin - Spacing.m, top = Spacing.xl),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text, style = monoStyle(11), color = IsitekiColors.Muted)
        if (link != null) {
            Text(
                link,
                style = monoStyle(11),
                color = IsitekiColors.White,
                modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onLink).padding(Spacing.m),
            )
        }
    }
}
