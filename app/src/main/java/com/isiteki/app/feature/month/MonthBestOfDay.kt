package com.isiteki.app.feature.month

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.domain.rules.limitBestOfDay
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.datetime.LocalDate

/** `LO MEJOR DEL DÍA`: una línea por día del mes, como en el cuaderno. */
internal fun LazyListScope.bestOfDaySection(lines: List<BestOfDayUi>, onSave: (LocalDate, String) -> Unit) {
    item(key = "best-label") {
        SectionLabel("LO MEJOR DEL DÍA", Modifier.padding(start = SideMargin, top = Spacing.xl, bottom = Spacing.s))
    }
    items(lines, key = { "best-${it.date}" }) { line -> BestOfDayLine(line) { onSave(line.date, it) } }
}

/** `9 X   Terminé la API de la fase 1.` Hoy y ayer abierto se escriben aquí mismo (≤ 80). */
@Composable
private fun BestOfDayLine(line: BestOfDayUi, onSave: (String) -> Unit) {
    val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(line.label, style = monoStyle(12), color = IsitekiColors.Muted, modifier = Modifier.width(44.dp))
        when {
            line.editable -> InlineLineField(
                initial = line.text,
                limit = ::limitBestOfDay,
                style = style,
                placeholder = "Lo mejor de este día",
                onSave = onSave,
                modifier = Modifier.weight(1f),
            )
            line.text.isNotEmpty() -> Text(line.text, style = style, color = IsitekiColors.White, modifier = Modifier.weight(1f))
            else -> Box(Modifier.weight(1f).height(1.dp).background(IsitekiColors.Line))
        }
    }
}

/**
 * Campo de una línea sin marco, sobre una línea fina. Lo escrito se guarda al salir: al perder el
 * foco, al pulsar «Hecho» o al desaparecer de la pantalla con cambios. [limit] recorta lo que admite.
 */
@Composable
internal fun InlineLineField(
    initial: String,
    limit: (String) -> String,
    style: TextStyle,
    placeholder: String,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    var focused by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(text)
    val save by rememberUpdatedState(onSave)
    val dirty = { latest != initial }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(autoFocus) { if (autoFocus) focus.requestFocus() }
    DisposableEffect(Unit) { onDispose { if (dirty()) save(latest) } }

    Box(modifier.padding(vertical = Spacing.xs)) {
        if (text.isEmpty() && !focused) Text(placeholder, style = style, color = IsitekiColors.Muted)
        BasicTextField(
            value = text,
            onValueChange = { text = limit(it) },
            singleLine = true,
            textStyle = style.copy(color = IsitekiColors.White),
            cursorBrush = SolidColor(IsitekiColors.White),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .onFocusChanged {
                    // Con [autoFocus] (mantra) salir sin cambios también cierra la edición.
                    if (focused && !it.isFocused && (dirty() || autoFocus)) save(latest)
                    focused = it.isFocused
                },
        )
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(IsitekiColors.Line))
    }
}
