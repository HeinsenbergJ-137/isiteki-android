package com.isiteki.app.feature.month

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.DayHeatKind
import com.isiteki.app.domain.rules.WeekState
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalDate

/**
 * Margen del calendario: más estrecho que el de la pantalla para que, en un móvil de 360 dp, cada
 * día mida al menos 44 dp de ancho ((360 − 2 × 12 − 6 × 4) / 7 ≈ 44,6).
 */
internal val CalendarMargin = Spacing.m

/** Franja de arriba de cada casilla, la del número: el relleno parcial nunca la tapa. */
private val NumberBand = 18.dp

private val DayLetters = listOf("L", "M", "X", "J", "V", "S", "D")

/**
 * Calendario de calor (D-040): 7 columnas de lunes a domingo, una casilla por día. Completo en blanco
 * con brillo, a medias relleno gris desde abajo, vacío solo con borde (nunca una X), antes de la app
 * rayado, futuro y neutro con el número en gris oscuro, hoy con contorno de 2 dp y un punto si tiene
 * «Lo mejor del día». Tocar un día abre su hoja.
 */
@Composable
internal fun HeatCalendar(blanks: Int, days: List<HeatDayUi>, onOpen: (LocalDate) -> Unit) {
    val slots: List<HeatDayUi?> = List(blanks) { null } + days
    Column(Modifier.fillMaxWidth().padding(horizontal = CalendarMargin), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            DayLetters.forEach {
                Text(it, style = monoStyle(10), color = IsitekiColors.Muted, modifier = Modifier.weight(1f).padding(start = 2.dp))
            }
        }
        slots.chunked(7).forEach { week ->
            HeatRow(week + List(7 - week.size) { null }, onOpen)
        }
    }
}

/** Fila de 7 casillas (también la de SEMANA). Un hueco es `null`. */
@Composable
internal fun HeatRow(days: List<HeatDayUi?>, onOpen: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        days.forEach { day ->
            if (day == null) Spacer(Modifier.weight(1f)) else HeatCell(day, { onOpen(day.date) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeatCell(day: HeatDayUi, onClick: () -> Unit, modifier: Modifier) {
    val dark = day.kind == DayHeatKind.FULL
    Box(
        modifier
            .aspectRatio(1f)
            .heightIn(min = 44.dp)
            .drawBehind { drawHeat(day) }
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = day.description
                onClick(label = "Abrir el día") {
                    onClick()
                    true
                }
            },
    ) {
        Text(
            day.number,
            style = monoStyle(11),
            color = when {
                dark -> IsitekiColors.Black
                day.kind == DayHeatKind.FUTURE || day.kind == DayHeatKind.NEUTRAL -> IsitekiColors.Muted
                else -> IsitekiColors.Secondary
            },
            modifier = Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = 2.dp),
        )
    }
}

private fun DrawScope.drawHeat(day: HeatDayUi) {
    val stroke = 1.dp.toPx()
    when (day.kind) {
        DayHeatKind.FULL -> {
            // Brillo: un halo blanco tenue alrededor y el día sólido.
            val halo = 2.dp.toPx()
            drawRect(IsitekiColors.Glow.copy(alpha = 0.35f), Offset(-halo, -halo), Size(size.width + 2 * halo, size.height + 2 * halo))
            drawRect(IsitekiColors.White)
        }
        DayHeatKind.PARTIAL -> {
            // El relleno sube desde abajo y deja libre la franja del número, para que siempre se lea.
            val h = (size.height - NumberBand.toPx()) * day.fraction
            drawRect(IsitekiColors.Secondary, Offset(0f, size.height - h), Size(size.width, h))
        }
        DayHeatKind.BEFORE_APP -> drawHatch()
        DayHeatKind.EMPTY, DayHeatKind.FUTURE, DayHeatKind.NEUTRAL -> Unit
    }
    if (day.kind != DayHeatKind.FULL) {
        drawRect(
            IsitekiColors.Line,
            Offset(stroke / 2, stroke / 2),
            Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke),
        )
    }
    if (day.isToday) {
        val w = 2.dp.toPx()
        drawRect(
            if (day.kind == DayHeatKind.FULL) IsitekiColors.Black else IsitekiColors.White,
            Offset(w / 2, w / 2),
            Size(size.width - w, size.height - w),
            style = Stroke(w),
        )
    }
    if (day.hasNote) {
        val dot = 4.dp.toPx()
        val inset = 4.dp.toPx()
        drawRect(
            if (day.kind == DayHeatKind.FULL) IsitekiColors.Black else IsitekiColors.White,
            Offset(size.width - inset - dot, inset),
            Size(dot, dot),
        )
    }
}

/** Rayado fino en diagonal: lo anterior al primer día en la app. */
internal fun DrawScope.drawHatch() {
    drawRect(IsitekiColors.Surface)
    val step = 5.dp.toPx()
    clipRect {
        var d = -size.height
        while (d < size.width) {
            drawLine(IsitekiColors.Line, Offset(d, size.height), Offset(d + size.height, 0f), 1.dp.toPx())
            d += step
        }
    }
}

/**
 * Semanas del mes: `S1 … S5`. Contada en blanco, no contada con borde, la actual con su % y la raya
 * del 70 % (semana parcial incluida, D-020).
 */
@Composable
internal fun WeekStrip(weeks: List<WeekStripUi>) {
    if (weeks.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        weeks.forEach { week ->
            val counted = week.state == WeekState.COUNTED
            val current = week.state == WeekState.CURRENT
            val description = when (week.state) {
                WeekState.COUNTED -> "contada"
                WeekState.CURRENT -> week.percent?.let { "en curso, $it %" } ?: "en curso"
                WeekState.FUTURE -> "aún no ha llegado"
                WeekState.BEFORE_APP -> "antes de la app"
                WeekState.NOT_COUNTED, WeekState.UNLOGGED -> "no contada"
            }
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .border(BorderWidth, if (week.state == WeekState.FUTURE) IsitekiColors.Line else IsitekiColors.Secondary)
                    .drawBehind { if (counted) drawRect(IsitekiColors.White) }
                    .clearAndSetSemantics { contentDescription = "${week.label}, $description" }
                    .padding(Spacing.xs),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(week.label, style = monoStyle(10), color = if (counted) IsitekiColors.Black else IsitekiColors.Secondary)
                // Sin nada esperado el % no existe: `—` y sin barra, como en SEMANA.
                if (current) {
                    Text(week.percent?.let { "$it %" } ?: "—", style = monoStyle(10), color = IsitekiColors.White)
                    week.percent?.let { GoalBar(it / 100f) }
                }
            }
        }
    }
}
