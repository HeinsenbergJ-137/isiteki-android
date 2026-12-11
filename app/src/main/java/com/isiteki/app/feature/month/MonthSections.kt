package com.isiteki.app.feature.month

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.SLEEP_GOOD_HOURS
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalDate

private const val SLEEP_SCALE_MAX = 10f

/** HORAS: `+7 h 15 min` y una barra por área de más a menos; en MES, la línea del área más cercana a subir. */
@Composable
internal fun HoursSection(title: String, hours: HoursUi) {
    SectionTitle(title)
    Column(Modifier.padding(horizontal = SideMargin, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(hours.total, style = monoStyle(20), color = IsitekiColors.White)
        hours.bars.forEach { bar ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(bar.area, style = MaterialTheme.typography.bodyMedium, color = IsitekiColors.White, modifier = Modifier.width(88.dp))
                Box(Modifier.weight(1f).height(8.dp).background(IsitekiColors.Line)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(bar.fraction.coerceIn(0f, 1f)).background(IsitekiColors.White))
                }
                Text(bar.text, style = monoStyle(11), color = IsitekiColors.Secondary, modifier = Modifier.width(80.dp))
            }
        }
        hours.closest?.let { Text(it, style = monoStyle(11), color = IsitekiColors.Secondary) }
    }
}

/**
 * SUEÑO: una barra por noche (la que terminó ese día, D+1) con la raya de 7 h y la media. En MES, la
 * frase de sueño y cumplimiento si hay datos de sobra. Sin datos, una línea gris.
 */
@Composable
internal fun SleepSection(title: String, sleep: SleepUi) {
    SectionTitle(title)
    Column(Modifier.padding(horizontal = SideMargin, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        if (sleep.isEmpty) {
            Text("Sin noches registradas.", style = monoStyle(11), color = IsitekiColors.Muted)
            return@Column
        }
        SleepBars(sleep.nights, Modifier.fillMaxWidth().height(64.dp))
        sleep.average?.let { Text(it, style = monoStyle(11), color = IsitekiColors.Secondary) }
        sleep.insight?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = IsitekiColors.White) }
    }
}

@Composable
private fun SleepBars(nights: List<Float?>, modifier: Modifier) {
    val recorded = nights.count { it != null }
    Canvas(modifier.semantics { contentDescription = "Sueño: $recorded noches registradas" }) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (nights.size - 1)) / nights.size
        nights.forEachIndexed { i, hours ->
            if (hours == null) return@forEachIndexed
            val h = size.height * (hours / SLEEP_SCALE_MAX).coerceIn(0f, 1f)
            drawRect(
                if (hours >= SLEEP_GOOD_HOURS) IsitekiColors.White else IsitekiColors.Secondary,
                Offset(i * (w + gap), size.height - h),
                Size(w, h),
            )
        }
        val y = size.height * (1 - SLEEP_GOOD_HOURS / SLEEP_SCALE_MAX)
        val dots = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
        drawLine(IsitekiColors.Muted, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dots)
    }
}

/** LO MEJOR: `JUE 10   Terminé la API`. Tocar una línea abre su día. */
@Composable
internal fun NotesSection(
    title: String,
    notes: List<NoteLineUi>,
    emptyText: String?,
    onOpen: (LocalDate) -> Unit,
    link: String? = null,
    onLink: () -> Unit = {},
) {
    if (notes.isEmpty() && emptyText == null) return
    SectionTitle(title, link, onLink)
    if (notes.isEmpty()) {
        Text(
            emptyText.orEmpty(),
            style = monoStyle(11),
            color = IsitekiColors.Muted,
            modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.s),
        )
    }
    notes.forEach { note ->
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(role = Role.Button) { onOpen(note.date) }
                .padding(horizontal = SideMargin, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Text(note.label, style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.width(56.dp))
            Text(note.text, style = MaterialTheme.typography.bodyMedium, color = IsitekiColors.White)
        }
    }
}

/** FRENTE A NOVIEMBRE: dos líneas mono, sin flechas ni colores. */
@Composable
internal fun ComparisonSection(c: ComparisonUi) {
    SectionTitle(c.title)
    Column(Modifier.padding(horizontal = SideMargin, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(c.percent, style = monoStyle(12), color = IsitekiColors.White)
        Text(c.hours, style = monoStyle(12), color = IsitekiColors.White)
    }
}
