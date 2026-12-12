package com.isiteki.app.feature.prepare

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.rules.REFLECTION_MAX
import com.isiteki.app.domain.rules.REFLECTION_MIN
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

// Reflexión del mes que se cierra y protagonista del mes en «Prepara el mes» (D-039).

/** Primer paso: Foco, Energía y Avance, cada uno con 10 casillas rectas. Todo es opcional. */
@Composable
internal fun ColumnScope.ReflectionStep(reflection: ReflectionUi, onPick: (ReflectionField, Int) -> Unit) {
    Text("¿Cómo cerró el mes?", style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White)
    Text("Opcional. Solo lo ves tú.", style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.padding(top = Spacing.xs))
    ReflectionField.entries.forEach { field ->
        ReflectionRow(field, reflection.values[field]) { onPick(field, it) }
    }
}

/** `FOCO` y una fila de 10 casillas: rellenas hasta el valor elegido; el número elegido, en blanco. */
@Composable
private fun ReflectionRow(field: ReflectionField, value: Int?, onPick: (Int) -> Unit) {
    Column(Modifier.padding(top = Spacing.l)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(field.label, style = monoStyle(11), color = IsitekiColors.Muted)
            Text(value?.toString() ?: "—", style = monoStyle(12), color = if (value != null) IsitekiColors.White else IsitekiColors.Muted)
        }
        Row(Modifier.fillMaxWidth().padding(top = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            (REFLECTION_MIN..REFLECTION_MAX).forEach { n ->
                val filled = value != null && n <= value
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .border(BorderWidth, if (n == value) IsitekiColors.White else IsitekiColors.Secondary)
                        .background(if (filled) IsitekiColors.White else IsitekiColors.Black)
                        .semantics {
                            contentDescription = "${field.label} $n"
                            selected = n == value
                        }
                        .clickable(role = Role.RadioButton) { onPick(n) },
                )
            }
        }
    }
}

/** Línea del formulario con la reflexión (`[FOCO 7 · …]` o `Sin reflexión.`); tocarla vuelve al paso. */
@Composable
internal fun ReflectionSummary(reflection: ReflectionUi, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(reflection.label, style = monoStyle(11), color = IsitekiColors.Muted, modifier = Modifier.padding(end = Spacing.m))
        Text(
            "${reflection.summary} ›",
            style = monoStyle(12),
            color = IsitekiColors.Secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** `PROTAGONISTA (opcional)`: un toque elige un hábito que sigue; otro toque lo quita. */
@Composable
internal fun ColumnScope.LeadSection(options: List<LeadOptionUi>, onToggle: (String) -> Unit) {
    if (options.isEmpty()) return
    Text(
        "PROTAGONISTA (opcional)",
        style = monoStyle(11),
        color = IsitekiColors.Muted,
        modifier = Modifier.padding(top = Spacing.l, bottom = Spacing.s),
    )
    options.forEach { option ->
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.RadioButton) { onToggle(option.id) }
                .semantics { selected = option.selected }
                .padding(vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Box(
                Modifier
                    .size(14.dp)
                    .border(BorderWidth, IsitekiColors.White)
                    .background(if (option.selected) IsitekiColors.White else IsitekiColors.Black),
            )
            Text(
                option.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (option.selected) IsitekiColors.White else IsitekiColors.Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
