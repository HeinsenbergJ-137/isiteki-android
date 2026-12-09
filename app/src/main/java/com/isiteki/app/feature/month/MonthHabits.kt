package com.isiteki.app.feature.month

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.ReorderableList
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/** Clave del bloque «Hábitos del mes»: se baja hasta aquí desde Ajustes. */
internal const val HABITS_KEY = "habits"

/**
 * Elementos de la lista desde [HABITS_KEY] hasta el final: la etiqueta, la lista, `+ AÑADIR` y los
 * archivados. Sirve para bajar hasta la etiqueta; cambia con [habitsSection].
 */
internal fun habitsTail(archived: List<MonthHabitUi>, showArchived: Boolean): Int =
    3 + if (archived.isEmpty()) 0 else 1 + if (showArchived) archived.size else 0

/**
 * «Hábitos del mes» (D-031): el único sitio para crear, editar, archivar y reordenar hábitos. Los
 * activos con asa ≡, `+ AÑADIR` y los archivados plegados.
 */
internal fun LazyListScope.habitsSection(state: MonthUiState, showArchived: Boolean, onToggleArchived: () -> Unit, actions: MonthActions) {
    item(key = HABITS_KEY) {
        SectionLabel("HÁBITOS DEL MES", Modifier.padding(start = SideMargin, top = Spacing.xl, bottom = Spacing.s))
    }
    item(key = "habits-list") {
        ReorderableList(
            items = state.habits,
            idOf = { it.id },
            failures = state.reorderFailures,
            handleLabel = { "Reordenar ${it.title}" },
            onReorder = actions.onReorder,
        ) { habit ->
            HabitLine(
                habit,
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(role = Role.Button) { actions.onOpenHabit(habit.id) }
                    .padding(start = SideMargin),
            )
        }
    }
    item(key = "habits-add") {
        Text(
            "+ AÑADIR",
            style = monoStyle(13),
            color = IsitekiColors.White,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = actions.onNewHabit)
                .padding(horizontal = SideMargin, vertical = Spacing.l),
        )
    }
    archivedHabits(state.archived, showArchived, onToggleArchived)
}

/** Archivados plegados: `ARCHIVADOS 2 ▾`; desplegados, en gris y sin asa. */
private fun LazyListScope.archivedHabits(archived: List<MonthHabitUi>, showArchived: Boolean, onToggleArchived: () -> Unit) {
    if (archived.isEmpty()) return
    item(key = "habits-archived") {
        Text(
            "ARCHIVADOS ${archived.size} ${if (showArchived) "▴" else "▾"}",
            style = monoStyle(12),
            color = IsitekiColors.Muted,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggleArchived)
                .padding(horizontal = SideMargin, vertical = Spacing.m),
        )
    }
    if (showArchived) {
        items(archived, key = { "archived-${it.id}" }) { habit ->
            HabitLine(habit, Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.m), dimmed = true)
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        }
    }
}

/** Nombre con su forma de tipo, `Cuerpo · 45 min · L M X J V · 07:00` y `desde el 1 ENE` si toca. */
@Composable
private fun HabitLine(habit: MonthHabitUi, modifier: Modifier, dimmed: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            HabitTypeGlyph(habit.type, size = 8.dp, color = if (dimmed) IsitekiColors.Muted else IsitekiColors.White)
            Text(
                habit.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (dimmed) IsitekiColors.Muted else IsitekiColors.White,
                maxLines = 1,
            )
        }
        Text(habit.detail, style = monoStyle(11), color = IsitekiColors.Muted, maxLines = 1)
        habit.upcoming?.let { Text(it, style = monoStyle(11), color = IsitekiColors.Muted, maxLines = 1) }
    }
}
