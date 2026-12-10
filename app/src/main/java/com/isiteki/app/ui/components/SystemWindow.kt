package com.isiteki.app.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.coroutines.delay

// Lenguaje SISTEMA (D-026): ventanas de sistema flotando sobre negro, mensajes secos entre
// corchetes y una aparición con brillo. Blanco y negro, esquinas rectas, sin sombras ni degradados.

private val BracketArm = 10.dp
private val BracketThickness = 2.dp

/** Hueco alrededor de la ventana para que los corchetes de esquina quepan por fuera del borde. */
private val BracketRoom = 4.dp
private val GlowBandHeight = 24.dp
private const val OPEN_MS = 180
private const val GLOW_MS = 250

/** Etiqueta de la cabecera de toda ventana y aviso de sistema. */
const val SYSTEM_BRACKET = "[ SISTEMA ]"

/** Si el usuario activó «Quitar animaciones» de Android: entonces todo aparece sin animar. */
@Composable
fun rememberReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/**
 * Ventana de sistema: fondo `Surface`, borde de 1 dp en `Glow`, corchetes de esquina blancos por
 * fuera del borde y la cabecera `[ SISTEMA ]` con una [label] opcional a la derecha.
 *
 * Al entrar (una sola vez) se abre desde una línea horizontal en su centro en 180 ms y después una
 * franja de brillo la recorre de arriba abajo en 250 ms. Sin animación si «Quitar animaciones» está
 * activado o si [animate] es `false`.
 */
@Composable
fun SystemWindow(
    modifier: Modifier = Modifier,
    label: String? = null,
    animate: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val still = !animate || rememberReduceMotion()
    val open = remember { Animatable(if (still) 1f else 0f) }
    // Posición de la franja de brillo: 0 arriba, 1 abajo; fuera de [0, 1) no se dibuja.
    val glow = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        open.animateTo(1f, tween(OPEN_MS, easing = LinearEasing))
        glow.animateTo(1f, tween(GLOW_MS, easing = LinearEasing))
    }

    Box(
        modifier
            .padding(BracketRoom)
            .graphicsLayer {
                scaleY = open.value
                transformOrigin = TransformOrigin.Center
            }
            .drawWithContent {
                drawContent()
                drawCornerBrackets()
                val progress = glow.value
                if (progress > 0f && progress < 1f) {
                    val band = GlowBandHeight.toPx()
                    val y = progress * (size.height + band) - band
                    clipRect { drawRect(IsitekiColors.GlowBand, topLeft = Offset(0f, y), size = Size(size.width, band)) }
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(IsitekiColors.Surface)
                .border(BorderWidth, IsitekiColors.Glow),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(SYSTEM_BRACKET, style = monoStyle(11), color = IsitekiColors.Secondary)
                Spacer(Modifier.weight(1f))
                label?.let { Text(it, style = monoStyle(11), color = IsitekiColors.Secondary) }
            }
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
            Column(Modifier.fillMaxWidth().padding(Spacing.l), content = content)
        }
    }
}

/** Dos trazos de 10 × 2 dp en cada esquina, por fuera del borde, como un visor. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCornerBrackets() {
    val arm = BracketArm.toPx()
    val t = BracketThickness.toPx()
    val gap = 1.dp.toPx()
    val o = t + gap // los trazos empiezan fuera del borde
    val w = size.width
    val h = size.height
    val color = IsitekiColors.White
    // Arriba a la izquierda.
    drawRect(color, Offset(-o, -o), Size(arm, t))
    drawRect(color, Offset(-o, -o), Size(t, arm))
    // Arriba a la derecha.
    drawRect(color, Offset(w + o - arm, -o), Size(arm, t))
    drawRect(color, Offset(w + o - t, -o), Size(t, arm))
    // Abajo a la izquierda.
    drawRect(color, Offset(-o, h + o - t), Size(arm, t))
    drawRect(color, Offset(-o, h + o - arm), Size(t, arm))
    // Abajo a la derecha.
    drawRect(color, Offset(w + o - arm, h + o - t), Size(arm, t))
    drawRect(color, Offset(w + o - t, h + o - arm), Size(t, arm))
}

/** Aviso de sistema pendiente de mostrar. [id] distinto por aviso, para repetir el mismo texto. */
data class SystemNoticeUi(val id: Long, val text: String)

/**
 * Aviso de sistema de hasta 2 líneas (el texto entero cabe en un móvil estrecho): baja desde arriba, se queda 2 s
 * ([visibleMillis]) y se va solo. No bloquea (no
 * captura toques) y no tiene botón de cerrar. Texto: `[ SISTEMA ] Ajuste guardado.`
 * Se coloca encima del contenido, en un `Box` a pantalla completa.
 */
@Composable
fun SystemNotice(
    notice: SystemNoticeUi?,
    onShown: (Long) -> Unit,
    modifier: Modifier = Modifier,
    visibleMillis: Long = NOTICE_VISIBLE_MS,
) {
    var visible by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val still = rememberReduceMotion()
    LaunchedEffect(notice?.id) {
        val current = notice ?: return@LaunchedEffect
        text = current.text
        visible = true
        delay(visibleMillis)
        visible = false
        if (!still) delay(NOTICE_SLIDE_MS.toLong())
        onShown(current.id)
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s),
        enter = if (still) androidx.compose.animation.EnterTransition.None else slideInVertically(tween(NOTICE_SLIDE_MS)) { -it * 2 },
        exit = if (still) androidx.compose.animation.ExitTransition.None else slideOutVertically(tween(NOTICE_SLIDE_MS)) { -it * 2 },
    ) {
        Box(
            Modifier
                .padding(BracketRoom)
                .drawWithContent {
                    drawContent()
                    drawCornerBrackets()
                }
                .fillMaxWidth()
                .background(IsitekiColors.Surface)
                .border(BorderWidth, IsitekiColors.Glow)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = Spacing.l, vertical = Spacing.m),
        ) {
            Text(
                "$SYSTEM_BRACKET $text",
                style = monoStyle(13),
                color = IsitekiColors.White,
                maxLines = NOTICE_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val NOTICE_VISIBLE_MS = 2_000L
private const val NOTICE_MAX_LINES = 2
private const val NOTICE_SLIDE_MS = 200

/**
 * Arranque del sistema antes del paso 1 del onboarding (unos 2 s): pantalla negra y una ventana de
 * sistema que escribe [lines] línea a línea, 25 ms por carácter. Un toque lo salta.
 */
@Composable
fun SystemBoot(lines: List<String>, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val still = rememberReduceMotion()
    val total = lines.sumOf { it.length }
    var typed by remember { mutableIntStateOf(if (still) total else 0) }
    LaunchedEffect(Unit) {
        // Tiempo contado por las propias esperas: la UI no lee el reloj (ARCHITECTURE.md).
        var waited = 0L
        if (!still) {
            delay((OPEN_MS + GLOW_MS).toLong())
            waited += OPEN_MS + GLOW_MS
            while (typed < total) {
                delay(TYPE_MS)
                waited += TYPE_MS
                typed++
            }
        }
        // Se queda hasta completar los 2 s, para que se pueda leer.
        delay((BOOT_MS - waited).coerceAtLeast(0))
        onDone()
    }
    Box(
        modifier
            .fillMaxSize()
            .background(IsitekiColors.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone)
            .padding(horizontal = Spacing.xl),
        contentAlignment = Alignment.Center,
    ) {
        SystemWindow(Modifier.fillMaxWidth()) {
            var left = typed
            lines.forEach { line ->
                val shown = line.take(left.coerceAtLeast(0))
                left -= line.length
                // La línea entera ocupa su sitio desde el principio: el texto no salta al escribirse.
                Box {
                    Text(line, style = monoStyle(14), color = IsitekiColors.Black.copy(alpha = 0f))
                    Text(shown, style = monoStyle(14), color = IsitekiColors.White)
                }
                Spacer(Modifier.height(Spacing.xs).width(1.dp))
            }
        }
    }
}

private const val TYPE_MS = 25L
private const val BOOT_MS = 2_000L
