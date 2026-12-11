package com.isiteki.app.feature.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.ui.components.drawCross
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.SpaceGrotesk
import com.isiteki.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate

// ---- Fila de hábito con celebración micro ----

/**
 * Fila de un hábito. En HOY ([onOpen] no nulo, D-028) el cuadrado marca y el nombre abre «Solo
 * hoy», cada zona de al menos 48 dp, con la hora a la izquierda si [timeColumn] (dentro de la zona
 * que marca, alineada con el margen). En AYER ([onOpen]
 * nulo) toda la fila marca, como siempre (D-022).
 */
@Composable
internal fun HabitRow(
    row: HabitRowUi,
    /** Día de la lista que contiene la fila: la celebración solo sale en la fila de su día. */
    rowDate: LocalDate?,
    micro: MicroCelebration?,
    actions: TodayActions,
    /** `null`: fila de solo lectura (ayer ya cerrado). */
    onCheck: (() -> Unit)?,
    onOpen: (() -> Unit)? = null,
    timeColumn: Boolean = false,
) {
    val celebration = micro?.takeIf { it.habitId == row.id && it.date == rowDate }
    CelebrationEffect(celebration, actions)
    val status = "${row.title}, ${if (row.done) "cumplido" else "pendiente"}"
    Column {
        Box(Modifier.leadBorder(row.lead)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .then(if (onOpen == null) Modifier.checkClick(onCheck, status) else Modifier)
                    .padding(horizontal = SideMargin),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onOpen == null) {
                    if (timeColumn) TimeCell(row)
                    HabitCheck(row.type, row.done)
                    Spacer(Modifier.width(Spacing.l))
                } else {
                    CheckZone(row, timeColumn, Modifier.checkClick(onCheck, status))
                }
                HabitText(row, Modifier.weight(1f).fillMaxHeight().then(if (onOpen != null) Modifier.openClick(onOpen) else Modifier))
                row.weekly?.let {
                    Spacer(Modifier.width(Spacing.m))
                    Text(it, style = mono(14), color = if (row.weeklyMet) IsitekiColors.White else IsitekiColors.Secondary)
                    if (row.partialWeek) Text(" · semana parcial", style = mono(12), color = IsitekiColors.Muted)
                }
            }
            celebration?.let { FloatingBadge(it.badge, it.id, Modifier.align(Alignment.CenterEnd).padding(end = SideMargin + 56.dp)) }
        }
        celebration?.let {
            Text(
                it.message,
                style = mono(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.padding(start = SideMargin, end = SideMargin, bottom = Spacing.s),
            )
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

/** Vibra (si toca) y retira la celebración micro a los 2 s. */
@Composable
private fun CelebrationEffect(celebration: MicroCelebration?, actions: TodayActions) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(celebration?.id) {
        val c = celebration ?: return@LaunchedEffect
        // Lo marcado tarde no vibra (haptic = false): la recompensa fuerte es para cumplir a tiempo.
        // Se consume al hacerlo, para no vibrar otra vez si la fila se recompone.
        if (c.haptic) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            actions.microHaptic(c.id)
        }
        delay(2_000)
        actions.microShown(c.id)
    }
}

/** Marca o desmarca: casilla accesible. Sin [onCheck], sin toque (solo lectura). */
private fun Modifier.checkClick(onCheck: (() -> Unit)?, status: String): Modifier =
    clickable(enabled = onCheck != null, role = Role.Checkbox, onClick = { onCheck?.invoke() })
        .semantics { contentDescription = status }

private fun Modifier.openClick(onOpen: () -> Unit): Modifier = clickable(role = Role.Button, onClickLabel = "Solo hoy", onClick = onOpen)

/**
 * Zona que marca en HOY: la hora (si hay columna) y la casilla, al menos 48 dp. La hora empieza en
 * el margen de la página; hora y casilla ocupan lo mismo que la zona de 48 dp más la columna de
 * antes, así el nombre no pierde sitio.
 */
@Composable
private fun CheckZone(row: HabitRowUi, timeColumn: Boolean, modifier: Modifier) {
    Row(modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        if (timeColumn) TimeCell(row)
        Box(Modifier.width(if (timeColumn) CheckWithTimeWidth else 48.dp), contentAlignment = Alignment.CenterStart) {
            HabitCheck(row.type, row.done)
        }
    }
}

/** Hora efectiva en mono 12 (`Secondary`; blanca si hoy cambia), o hueco si no tiene. */
@Composable
private fun TimeCell(row: HabitRowUi) {
    // En sp, como el texto: con letra grande la columna crece con él y la hora no se corta.
    val width = with(LocalDensity.current) { TimeColumnWidth.toDp() }
    Box(Modifier.width(width)) {
        row.time?.let {
            val color = if (row.timeChanged) IsitekiColors.White else IsitekiColors.Secondary
            Text(it, style = mono(12), color = color, maxLines = 1)
        }
    }
}

/** `07:00` en mono 12 cabe en 40 sp; con la casilla en 44 dp, la zona mide 84 dp (≥ 48). */
private val TimeColumnWidth = 40.sp
private val CheckWithTimeWidth = 44.dp

@Composable
private fun HabitText(row: HabitRowUi, modifier: Modifier) {
    val lit = row.done || row.weeklyMet
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Text(
            row.title,
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = SpaceGrotesk, fontSize = 17.sp),
            color = if (lit) IsitekiColors.White else IsitekiColors.Secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row {
            // Modo sereno (D-037): el pendiente más corto, el primero.
            if (row.startHere) Text("▸ empieza aquí · ", style = mono(12), color = IsitekiColors.White, maxLines = 1)
            Text(row.subtitle, style = mono(12), color = IsitekiColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Casilla de 28 dp con la forma del tipo; al marcar se rellena con un barrido de izquierda a derecha (250 ms). */
@Composable
private fun HabitCheck(type: HabitType, done: Boolean, size: Dp = 28.dp) {
    val fill by animateFloatAsState(
        targetValue = if (done) 1f else 0f,
        animationSpec = if (done) tween(250, easing = LinearEasing) else snap(),
        label = "check",
    )
    Canvas(Modifier.size(size)) {
        val thin = 1.dp.toPx()
        val thick = 2.dp.toPx()
        val outline = when (type) {
            HabitType.NON_NEGOTIABLE -> thick
            HabitType.ASPIRATIONAL, HabitType.AVOID -> thin
        }
        val color = if (done) IsitekiColors.White else IsitekiColors.Secondary
        drawRect(
            color,
            topLeft = Offset(outline / 2, outline / 2),
            size = Size(this.size.width - outline, this.size.height - outline),
            style = Stroke(outline),
        )
        when (type) {
            HabitType.AVOID -> clipRect(right = this.size.width * fill) { drawCross(IsitekiColors.White, thick, inset = 6.dp.toPx()) }
            else -> clipRect(right = this.size.width * fill) { drawRect(IsitekiColors.White) }
        }
        if (type == HabitType.AVOID && !done) drawCross(IsitekiColors.Line, thin, inset = 6.dp.toPx())
    }
}

/** `+45 min` que sube 24 dp y se desvanece (700 ms). */
@Composable
private fun FloatingBadge(text: String, id: Long, modifier: Modifier = Modifier) {
    val progress = remember(id) { Animatable(0f) }
    LaunchedEffect(id) { progress.animateTo(1f, tween(700)) }
    Text(
        text,
        style = mono(14).copy(fontWeight = FontWeight.Bold),
        color = IsitekiColors.White,
        modifier = modifier
            .offset(y = (-24).dp * progress.value)
            .alpha(1f - progress.value),
    )
}

/** Protagonista del mes (D-039): borde blanco de 2 dp a la izquierda de la fila, sin texto. También en «Quitados de hoy». */
internal fun Modifier.leadBorder(show: Boolean): Modifier = if (!show) {
    this
} else {
    drawBehind { drawRect(IsitekiColors.White, size = Size(2.dp.toPx(), size.height)) }
}
