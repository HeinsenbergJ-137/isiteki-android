package com.isiteki.app.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.theme.IsitekiColors

/**
 * Protagonista del mes (D-039): borde blanco de 2 dp a la izquierda de la fila, sin texto. En Hoy
 * (también en «Quitados de hoy»), en COMPROMISOS DE LA SEMANA y en las tarjetas de HÁBITOS (D-040).
 */
fun Modifier.leadBorder(show: Boolean): Modifier = if (!show) {
    this
} else {
    drawBehind { drawRect(IsitekiColors.White, size = Size(2.dp.toPx(), size.height)) }
}
