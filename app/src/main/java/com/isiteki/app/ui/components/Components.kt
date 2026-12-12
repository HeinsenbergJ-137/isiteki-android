package com.isiteki.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

// Piezas comunes en blanco y negro, formas rectas. Solo pintan estado: sin lógica de negocio.

/** Forma del tipo de hábito: relleno = no negociable, contorno = aspiracional, X = a evitar. */
@Composable
fun HabitTypeGlyph(type: HabitType, modifier: Modifier = Modifier, size: Dp = 12.dp, color: Color = IsitekiColors.White) {
    Canvas(modifier.size(size)) {
        val stroke = 1.5.dp.toPx()
        when (type) {
            HabitType.NON_NEGOTIABLE -> drawRect(color)
            HabitType.ASPIRATIONAL -> drawRect(
                color,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(this.size.width - stroke, this.size.height - stroke),
                style = Stroke(stroke),
            )
            HabitType.AVOID -> drawCross(color, stroke)
        }
    }
}

fun DrawScope.drawCross(color: Color, stroke: Float, inset: Float = 0f) {
    drawLine(color, Offset(inset, inset), Offset(size.width - inset, size.height - inset), stroke)
    drawLine(color, Offset(size.width - inset, inset), Offset(inset, size.height - inset), stroke)
}

/** Casilla de cumplido: contorno vacío o relleno blanco con marca negra. */
@Composable
fun DoneBox(done: Boolean, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) {
        val stroke = 1.dp.toPx()
        if (done) {
            drawRect(IsitekiColors.White)
            val check = Path().apply {
                moveTo(this@Canvas.size.width * 0.24f, this@Canvas.size.height * 0.52f)
                lineTo(this@Canvas.size.width * 0.42f, this@Canvas.size.height * 0.70f)
                lineTo(this@Canvas.size.width * 0.76f, this@Canvas.size.height * 0.32f)
            }
            drawPath(check, IsitekiColors.Black, style = Stroke(2.dp.toPx()))
        } else {
            drawRect(
                IsitekiColors.Secondary,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(this.size.width - stroke, this.size.height - stroke),
                style = Stroke(stroke),
            )
        }
    }
}

/** Botón principal: rectángulo blanco con texto negro; apagado, contorno gris. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RectangleShape,
        border = BorderStroke(BorderWidth, if (enabled) IsitekiColors.White else IsitekiColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = IsitekiColors.White,
            contentColor = IsitekiColors.Black,
            disabledContainerColor = IsitekiColors.Black,
            disabledContentColor = IsitekiColors.Muted,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Opción seleccionable rectangular (chip). Seleccionada: relleno blanco. */
@Composable
fun SelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val border = when {
        selected -> IsitekiColors.White
        enabled -> IsitekiColors.Line
        else -> IsitekiColors.Line.copy(alpha = 0.5f)
    }
    Box(
        modifier = modifier
            .background(if (selected) IsitekiColors.White else IsitekiColors.Black)
            .border(BorderWidth, border)
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                selected -> IsitekiColors.Black
                enabled -> IsitekiColors.Secondary
                else -> IsitekiColors.Muted
            },
        )
    }
}

/** Barra de progreso recta: pista en `Line`, relleno blanco. */
@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(IsitekiColors.Line),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .background(IsitekiColors.White),
        )
    }
}

/** Etiqueta de sistema en mono gris, p. ej. `// HÁBITOS DE HOY`. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.labelMedium, color = IsitekiColors.Muted)
}

/** Campo de texto recto de 1 línea. */
@Composable
fun IsitekiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    onDone: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = RectangleShape,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.Muted) },
        keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = ImeAction.Done),
        // Con [onDone], la tecla de hecho envía (alta rápida de tareas) en vez de solo cerrar el teclado.
        keyboardActions = onDone?.let { done -> KeyboardActions(onDone = { done() }) } ?: KeyboardActions.Default,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = IsitekiColors.White,
            unfocusedBorderColor = IsitekiColors.Line,
            cursorColor = IsitekiColors.White,
            focusedTextColor = IsitekiColors.White,
            unfocusedTextColor = IsitekiColors.White,
            focusedContainerColor = IsitekiColors.Black,
            unfocusedContainerColor = IsitekiColors.Black,
        ),
    )
}
