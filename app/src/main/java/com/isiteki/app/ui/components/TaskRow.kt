package com.isiteki.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

/**
 * Fila de una tarea suelta (D-041): casilla, título y, a la derecha, su etiqueta en mono (hora o día).
 * La comparten TAREAS y Hoy.
 *
 * @param label hora (`09:00`) o día de una atrasada (`LUN 7`); `null` si no tiene.
 * @param emphasis la etiqueta en blanco (una atrasada) en vez de gris claro (`Secondary`: legible a 12 sp).
 * @param onOpen tocar el título (abre su hoja); `null` si la fila no se edita (ya hecha).
 */
@Composable
fun TaskRow(
    title: String,
    done: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    emphasis: Boolean = false,
    onOpen: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .toggleable(value = done, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { contentDescription = title },
            contentAlignment = Alignment.Center,
        ) { DoneBox(done) }
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (done) TextDecoration.LineThrough else null),
            color = if (done) IsitekiColors.Muted else IsitekiColors.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier)
                .padding(vertical = Spacing.m),
        )
        label?.let { Text(it, style = monoStyle(12), color = if (emphasis) IsitekiColors.White else IsitekiColors.Secondary) }
    }
}
