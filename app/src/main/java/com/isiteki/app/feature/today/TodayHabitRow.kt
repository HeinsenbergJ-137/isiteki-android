package com.isiteki.app.feature.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HabitRow(
    row: HabitRowUi,
    /** Día de la lista que contiene la fila: la celebración solo sale en la fila de su día. */
    rowDate: LocalDate?,
    micro: MicroCelebration?,
    actions: TodayActions,
    /** `null`: fila de solo lectura (ayer ya cerrado). */
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    val lit = row.done || row.weeklyMet
    val celebration = micro?.takeIf { it.habitId == row.id && it.date == rowDate }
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
    Column {
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .combinedClickable(
                        enabled = onClick != null,
                        role = Role.Checkbox,
                        onClick = { onClick?.invoke() },
                        onLongClick = onLongClick,
                        onLongClickLabel = "Editar",
                    )
                    .semantics { contentDescription = "${row.title}, ${if (row.done) "cumplido" else "pendiente"}" }
                    .padding(horizontal = SideMargin),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HabitCheck(row.type, row.done)
                Spacer(Modifier.width(Spacing.l))
                Column(Modifier.weight(1f)) {
                    Text(
                        row.title,
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = SpaceGrotesk, fontSize = 17.sp),
                        color = if (lit) IsitekiColors.White else IsitekiColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(row.subtitle, style = mono(12), color = IsitekiColors.Muted)
                }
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
