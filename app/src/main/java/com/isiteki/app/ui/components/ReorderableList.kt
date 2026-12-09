package com.isiteki.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.monoStyle
import kotlin.math.roundToInt

/** Fila que se arrastra y cuánto se ha desplazado desde su sitio actual. Solo estado visual. */
private class DragState {
    var dragging by mutableStateOf<String?>(null)
    var offset by mutableFloatStateOf(0f)

    fun reset(id: String? = null) {
        dragging = id
        offset = 0f
    }

    /** Mueve [id] dentro de [order] según el desplazamiento acumulado (filas de [rowPx]). */
    fun <T> move(order: List<T>, id: String, idOf: (T) -> String, dy: Float, rowPx: Float): List<T> {
        offset += dy
        val from = order.indexOfFirst { idOf(it) == id }
        val to = (from + (offset / rowPx).roundToInt()).coerceIn(0, order.lastIndex)
        if (to == from) return order
        offset -= (to - from) * rowPx
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
}

/**
 * Lista con asa ≡ a la derecha de cada fila: arrastrarla reordena. El orden nuevo se guarda al
 * soltar ([onReorder], de arriba abajo); si el gesto se cancela o no se pudo guardar ([failures]
 * sube), vuelve al último orden guardado ([items]). El resto de la fila lo pinta [row].
 */
@Composable
fun <T> ReorderableList(
    items: List<T>,
    idOf: (T) -> String,
    failures: Int,
    handleLabel: (T) -> String,
    onReorder: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    rowHeight: Dp = 64.dp,
    row: @Composable RowScope.(T) -> Unit,
) {
    var order by remember(items, failures) { mutableStateOf(items) }
    // El gesto vive más que una composición: lee siempre la última lista guardada.
    val saved by rememberUpdatedState(items)
    val drag = remember { DragState() }
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }

    Column(modifier.fillMaxWidth()) {
        order.forEach { item ->
            val id = idOf(item)
            key(id) {
                val dragged = drag.dragging == id
                Column(
                    Modifier
                        .zIndex(if (dragged) 1f else 0f)
                        .graphicsLayer { translationY = if (dragged) drag.offset else 0f }
                        .background(if (dragged) IsitekiColors.Surface else IsitekiColors.Black),
                ) {
                    Row(Modifier.fillMaxWidth().height(rowHeight), verticalAlignment = Alignment.CenterVertically) {
                        row(item)
                        DragHandle(
                            label = handleLabel(item),
                            height = rowHeight,
                            modifier = Modifier.pointerInput(id) {
                                detectDragGestures(
                                    onDragStart = { drag.reset(id) },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        order = drag.move(order, id, idOf, amount.y, rowPx)
                                    },
                                    onDragEnd = {
                                        drag.reset()
                                        if (order.map(idOf) != saved.map(idOf)) onReorder(order.map(idOf))
                                    },
                                    onDragCancel = {
                                        drag.reset()
                                        order = saved
                                    },
                                )
                            },
                        )
                    }
                    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
                }
            }
        }
    }
}

@Composable
private fun DragHandle(label: String, height: Dp, modifier: Modifier) {
    Box(
        modifier
            .size(56.dp, height)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text("≡", style = monoStyle(20), color = IsitekiColors.Secondary)
    }
}
