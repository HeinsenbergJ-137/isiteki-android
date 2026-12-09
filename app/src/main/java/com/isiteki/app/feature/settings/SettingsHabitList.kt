package com.isiteki.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.monoStyle
import kotlin.math.roundToInt

private val HabitRowHeight = 64.dp

/**
 * Hábitos activos con asa ≡ a la derecha: arrastrarla los reordena. El orden nuevo se guarda al
 * soltar; si el gesto se cancela o no se pudo guardar ([failures] sube), vuelve al último orden
 * guardado ([habits]). Tocar el resto de la fila abre la hoja de editar hábito.
 */
@Composable
internal fun ReorderableHabits(
    habits: List<SettingsHabitUi>,
    failures: Int,
    onOpen: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
) {
    var order by remember(habits, failures) { mutableStateOf(habits) }
    // El gesto vive más que una composición: lee siempre la última lista guardada.
    val saved by rememberUpdatedState(habits)
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { HabitRowHeight.toPx() }

    Column(Modifier.fillMaxWidth()) {
        order.forEach { habit ->
            key(habit.id) {
                val dragged = dragging == habit.id
                Column(
                    Modifier
                        .zIndex(if (dragged) 1f else 0f)
                        .graphicsLayer { translationY = if (dragged) offset else 0f }
                        .background(if (dragged) IsitekiColors.Surface else IsitekiColors.Black),
                ) {
                    Row(Modifier.fillMaxWidth().height(HabitRowHeight), verticalAlignment = Alignment.CenterVertically) {
                        HabitInfo(
                            habit,
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(role = Role.Button) { onOpen(habit.id) }
                                .padding(start = SideMargin),
                        )
                        Box(
                            Modifier
                                .size(56.dp, HabitRowHeight)
                                .semantics { contentDescription = "Reordenar ${habit.title}" }
                                .pointerInput(habit.id) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragging = habit.id
                                            offset = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            offset += amount.y
                                            val from = order.indexOfFirst { it.id == habit.id }
                                            val to = (from + (offset / rowPx).roundToInt()).coerceIn(0, order.lastIndex)
                                            if (to != from) {
                                                order = order.toMutableList().apply { add(to, removeAt(from)) }
                                                offset -= (to - from) * rowPx
                                            }
                                        },
                                        onDragEnd = {
                                            dragging = null
                                            offset = 0f
                                            if (order.map { it.id } != saved.map { it.id }) onReorder(order.map { it.id })
                                        },
                                        onDragCancel = {
                                            dragging = null
                                            offset = 0f
                                            order = saved
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("≡", style = monoStyle(20), color = IsitekiColors.Secondary)
                        }
                    }
                    Divider()
                }
            }
        }
    }
}
