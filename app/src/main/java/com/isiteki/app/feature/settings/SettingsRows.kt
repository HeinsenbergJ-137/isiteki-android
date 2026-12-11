package com.isiteki.app.feature.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.rules.formatThousands
import com.isiteki.app.ui.components.AreaGlyph
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.SquareSwitch
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

internal val SideMargin = 20.dp

// ---- Filas ----

@Composable
internal fun Divider() = HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)

@Composable
internal fun ValueRow(title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) IsitekiColors.White else IsitekiColors.Muted,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = monoStyle(13), color = if (enabled) IsitekiColors.Secondary else IsitekiColors.Muted, maxLines = 1)
    }
    Divider()
}

@Composable
internal fun FutureRow(item: FutureSelf, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = Spacing.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            AreaGlyph(item.area, size = 12.dp)
            Text(
                item.area.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = IsitekiColors.White,
                modifier = Modifier.weight(1f),
            )
            Text("Meta: ${formatThousands(item.goalHours)} h", style = monoStyle(12), color = IsitekiColors.Muted)
        }
        Text(
            item.phrase.ifBlank { "Sin definir" },
            style = MaterialTheme.typography.bodyMedium,
            color = if (item.phrase.isBlank()) IsitekiColors.Muted else IsitekiColors.Secondary,
            maxLines = 2,
        )
    }
    Divider()
}

@Composable
internal fun ReminderRow(title: String, time: String, enabled: Boolean, onTime: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(64.dp).padding(end = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(role = Role.Button, onClick = onTime)
                .padding(start = SideMargin, end = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White, modifier = Modifier.weight(1f))
            Text(time, style = monoStyle(16), color = if (enabled) IsitekiColors.White else IsitekiColors.Muted)
        }
        SquareSwitch(checked = enabled, onToggle = onToggle)
    }
    Divider()
}

@Composable
internal fun SwitchRow(title: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(role = Role.Switch, onClick = onToggle)
            .padding(horizontal = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White, modifier = Modifier.weight(1f))
        SquareSwitch(checked = checked, onToggle = onToggle)
    }
    Divider()
}

@Composable
internal fun Label(text: String) {
    Text(
        text,
        style = monoStyle(12).copy(fontWeight = FontWeight.Bold),
        color = IsitekiColors.Muted,
        modifier = Modifier.padding(start = SideMargin, end = SideMargin, top = Spacing.l, bottom = Spacing.s),
    )
    Divider()
}

/**
 * Optimización de batería activa (D-038): la línea del sistema, en mono y entre corchetes, y `AJUSTAR`,
 * que abre los ajustes de batería.
 */
@Composable
internal fun BatteryRow(onAdjust: () -> Unit) {
    Column(Modifier.padding(horizontal = SideMargin, vertical = Spacing.m)) {
        Text("[Optimización de batería activa. Los avisos pueden llegar tarde.]", style = monoStyle(12), color = IsitekiColors.Secondary)
        Spacer(Modifier.height(Spacing.s))
        Box(
            Modifier
                .border(BorderWidth, IsitekiColors.White)
                .clickable(role = Role.Button, onClick = onAdjust)
                .padding(horizontal = Spacing.l, vertical = Spacing.s),
        ) {
            Text("AJUSTAR", style = monoStyle(13), color = IsitekiColors.White)
        }
    }
    Divider()
}

/** Línea informativa sin toque (p. ej. `Modo sereno activo hasta el jueves`, D-037). */
@Composable
internal fun InfoLine(text: String) {
    Text(
        text,
        style = monoStyle(12),
        color = IsitekiColors.Secondary,
        modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.m),
    )
    Divider()
}
