package com.isiteki.app.feature.today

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.components.DayPlanControls
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.leadBorder
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.SpaceGrotesk
import com.isiteki.app.ui.theme.Spacing
import kotlinx.datetime.LocalTime

// Plan del día desde Hoy (D-028): líneas de entrada al plan, quitados de hoy y hoja «Solo hoy».

/** Línea mono de una sola acción (`PLANIFICA HOY · 30 s ›`, `Planifica mañana ›`), 48 dp de alto. */
@Composable
internal fun PlanLine(text: String, color: Color, onClick: () -> Unit) {
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = SideMargin),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(text, style = mono(12), color = color)
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

/** `Quitados de hoy (N) ›` al final de la lista; abierto, cada uno con `Volver a hoy`. */
internal fun LazyListScope.skippedSection(state: TodayUiState, actions: TodayActions) {
    if (state.skipped.isEmpty()) return
    item {
        PlanLine(
            "Quitados de hoy (${state.skipped.size}) ${if (state.skippedOpen) "‹" else "›"}",
            IsitekiColors.Muted,
            actions.toggleSkipped,
        )
    }
    if (!state.skippedOpen) return
    items(state.skipped, key = { "s-${it.id}" }) { row -> SkippedRow(row) { actions.restore(row.id) } }
}

@Composable
private fun SkippedRow(row: HabitRowUi, onRestore: () -> Unit) {
    Column {
        Row(
            // El protagonista conserva su borde aunque se quite de hoy (Codex 8.2, hallazgo 10).
            Modifier.fillMaxWidth().height(56.dp).leadBorder(row.lead).padding(start = SideMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                row.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = SpaceGrotesk),
                color = IsitekiColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .height(56.dp)
                    .clickable(role = Role.Button, onClick = onRestore)
                    .padding(horizontal = SideMargin),
                contentAlignment = Alignment.Center,
            ) {
                Text("Volver a hoy", style = mono(12), color = IsitekiColors.White)
            }
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

/**
 * Franja de la sesión de enfoque en curso (D-032), arriba de Hoy: `▶ ENTRENAR   24:13` en mono con
 * borde `Glow`. Tocarla abre la pantalla de enfoque.
 */
@Composable
internal fun FocusStrip(strip: FocusStripUi, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = SideMargin, vertical = Spacing.s)
            .border(BorderWidth, IsitekiColors.Glow)
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 48.dp)
            .padding(horizontal = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            strip.label,
            style = mono(13),
            color = IsitekiColors.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(strip.time, style = mono(13), color = IsitekiColors.White)
    }
}

/** Eventos de la hoja «Solo hoy»: cada uno se guarda al momento. */
internal class SoloActions(
    val time: (LocalTime?) -> Unit,
    val minutes: (Int) -> Unit,
    val toggleSkip: () -> Unit,
    val edit: () -> Unit,
    val dismiss: () -> Unit,
    /** `EMPEZAR ENFOQUE · 45 min` o abrir el enfoque en curso (D-032). */
    val focus: () -> Unit,
)

/**
 * Hoja «Solo hoy · Entrenar» (D-028): hora, minutos y `QUITAR DE HOY` solo para hoy, sin botón
 * GUARDAR. Ya registrado: `Ya está hecho.` Debajo, `Editar hábito ›` (todos los días).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoloTodaySheet(solo: SoloTodayUi, actions: SoloActions) {
    ModalBottomSheet(
        onDismissRequest = actions.dismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        dragHandle = null,
    ) {
        Column(
            Modifier.padding(horizontal = SideMargin, vertical = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Text(solo.title, style = MaterialTheme.typography.titleLarge, color = IsitekiColors.White, maxLines = 1)
            solo.focus?.let { PrimaryButton(it.label, onClick = actions.focus) }
            if (solo.done) {
                Text("Ya está hecho.", style = mono(14), color = IsitekiColors.Secondary)
            } else {
                DayPlanControls(
                    setting = solo.setting,
                    skipLabel = "QUITAR DE HOY",
                    restoreLabel = "VOLVER A HOY",
                    onTime = actions.time,
                    onMinutes = actions.minutes,
                    onToggleSkip = actions.toggleSkip,
                )
            }
            LinkLabel("Editar hábito ›", onClick = actions.edit)
        }
    }
}
