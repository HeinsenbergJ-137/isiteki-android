package com.isiteki.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.isiteki.app.ui.components.ReorderableList

/**
 * Hábitos activos con asa ≡ a la derecha: arrastrarla los reordena ([ReorderableList]). Tocar el
 * resto de la fila abre la hoja de editar hábito.
 */
@Composable
internal fun ReorderableHabits(
    habits: List<SettingsHabitUi>,
    failures: Int,
    onOpen: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
) {
    ReorderableList(
        items = habits,
        idOf = { it.id },
        failures = failures,
        handleLabel = { "Reordenar ${it.title}" },
        onReorder = onReorder,
    ) { habit ->
        HabitInfo(
            habit,
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(role = Role.Button) { onOpen(habit.id) }
                .padding(start = SideMargin),
        )
    }
}
