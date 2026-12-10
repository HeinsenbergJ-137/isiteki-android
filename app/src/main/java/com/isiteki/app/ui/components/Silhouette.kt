package com.isiteki.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isiteki.app.R
import com.isiteki.app.ui.theme.IsitekiColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Siluetas del personaje (D-033): TÚ HOY, que respira y tiene partículas según el nivel global, y TU YO
// FUTURO, solo en contorno y rellena de abajo arriba. Blanco sobre negro; nada aleatorio. Con «Quitar
// animaciones» (o [animate] = false) todo queda quieto. Se usan en Personaje y en la celebración grande.

/** La referencia es negra sobre transparente: se pinta blanca conservando su forma. */
private val WhiteFigure = ColorFilter.tint(IsitekiColors.White, BlendMode.SrcIn)
private val GlowFigure = ColorFilter.tint(IsitekiColors.Glow, BlendMode.SrcIn)

private const val BREATH_MS = 2_000 // 1,00 → 1,02 → 1,00 en 4 s
private const val BREATH_SCALE = 1.02f
private const val SCAN_EVERY_MS = 6_000
private const val SCAN_PASS_MS = 1_500
private const val ORBIT_MS = 24_000

/**
 * TÚ HOY: la silueta blanca con su brillo, una respiración (escala de 1,00 a 1,02 en 4 s), una línea de
 * escaneo cada 6 s y [particles] partículas cuadradas en órbita, colocadas a partir de [level]. Con
 * [halo], un halo `Glow` detrás.
 *
 * @param glow intensidad del brillo (copia desenfocada detrás), de 0 a 1.
 */
@Composable
fun PresentSilhouette(
    level: Int,
    particles: Int,
    halo: Boolean,
    modifier: Modifier = Modifier,
    glow: Float = 0.7f,
    glowRadius: Dp = 16.dp,
    animate: Boolean = true,
) {
    val still = !animate || rememberReduceMotion()
    val motion = rememberSilhouetteMotion(still)
    val image = ImageBitmap.imageResource(R.drawable.referencia_personaje)
    Box(
        modifier.graphicsLayer {
            scaleX = motion.breath()
            scaleY = motion.breath()
        },
        contentAlignment = Alignment.Center,
    ) {
        if (halo) HaloBackground(Modifier.matchParentSize())
        // Brillo: copia desenfocada detrás (Android 12+; en versiones anteriores se ignora el desenfoque).
        Image(
            bitmap = image,
            contentDescription = null,
            colorFilter = WhiteFigure,
            contentScale = ContentScale.Fit,
            alpha = glow.coerceIn(0f, 1f),
            modifier = Modifier.fillMaxSize().blur(glowRadius, BlurredEdgeTreatment.Unbounded),
        )
        Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val fig = fitFigure(image)
            drawImage(image, dstOffset = fig.offset, dstSize = fig.size, colorFilter = WhiteFigure)
            drawParticles(particles, level, motion.orbit(), fig)
            drawScanLine(motion.scan(), fig)
        }
    }
}

/**
 * TU YO FUTURO: la misma silueta solo en contorno de 1 dp `White`, rellena de abajo arriba hasta
 * [fill] (0 a 1, el % del camino), y la línea de escaneo cada 6 s.
 */
@Composable
fun FutureSilhouette(fill: Float, modifier: Modifier = Modifier, animate: Boolean = true) {
    val still = !animate || rememberReduceMotion()
    val motion = rememberSilhouetteMotion(still, breathing = false)
    val image = ImageBitmap.imageResource(R.drawable.referencia_personaje)
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val fig = fitFigure(image)
        val stroke = 1.dp.toPx().roundToInt().coerceAtLeast(1)
        // Contorno: copias desplazadas 1 dp en las 8 direcciones y se vacía el interior.
        for (dx in -1..1) {
            for (dy in -1..1) {
                if (dx == 0 && dy == 0) continue
                drawImage(
                    image,
                    dstOffset = fig.offset + IntOffset(dx * stroke, dy * stroke),
                    dstSize = fig.size,
                    colorFilter = WhiteFigure,
                )
            }
        }
        drawImage(image, dstOffset = fig.offset, dstSize = fig.size, blendMode = BlendMode.DstOut)
        val top = fig.offset.y + fig.size.height * (1f - fill.coerceIn(0f, 1f))
        clipRect(top = top) { drawImage(image, dstOffset = fig.offset, dstSize = fig.size, colorFilter = GlowFigure) }
        drawScanLine(motion.scan(), fig)
    }
}

/** Halo del nivel 20 o más: un brillo blanco suave detrás de la silueta. */
@Composable
private fun HaloBackground(modifier: Modifier) {
    Canvas(modifier) {
        drawRect(
            Brush.radialGradient(
                colors = listOf(IsitekiColors.Glow.copy(alpha = 0.25f), Color.Transparent),
                center = center,
                radius = size.minDimension * 0.6f,
            ),
        )
    }
}

/** Valores de animación leídos al dibujar (sin recomponer en cada fotograma). Quietos: 1, sin escaneo, órbita en 0. */
private class SilhouetteMotion(val breath: () -> Float, val scan: () -> Float, val orbit: () -> Float)

@Composable
private fun rememberSilhouetteMotion(still: Boolean, breathing: Boolean = true): SilhouetteMotion {
    if (still) return remember { SilhouetteMotion({ 1f }, { 1f }, { 0f }) }
    val transition = rememberInfiniteTransition(label = "silueta")
    val breath by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (breathing) BREATH_SCALE else 1f,
        animationSpec = infiniteRepeatable(tween(BREATH_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "respiracion",
    )
    // Recorre la figura en 1,5 s y espera hasta completar los 6 s.
    val scan by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = SCAN_EVERY_MS
                0f at 0 using LinearEasing
                1f at SCAN_PASS_MS
            },
        ),
        label = "escaneo",
    )
    val orbit by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(ORBIT_MS, easing = LinearEasing)),
        label = "orbita",
    )
    return remember { SilhouetteMotion({ breath }, { scan }, { orbit }) }
}

/** Dónde cae la figura dentro del lienzo: encajada y centrada, como `ContentScale.Fit`. */
private class Figure(val offset: IntOffset, val size: IntSize) {
    val center: Offset get() = Offset(offset.x + size.width / 2f, offset.y + size.height / 2f)
}

private fun DrawScope.fitFigure(image: ImageBitmap): Figure {
    val scale = min(size.width / image.width, size.height / image.height)
    val w = (image.width * scale).roundToInt()
    val h = (image.height * scale).roundToInt()
    return Figure(IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()), IntSize(w, h))
}

/**
 * Línea de escaneo a la altura [progress] (0 arriba, 1 abajo; fuera de (0, 1) no se dibuja). Se pinta
 * en diferencia: negra sobre la figura blanca y blanca sobre el fondo negro.
 */
private fun DrawScope.drawScanLine(progress: Float, fig: Figure) {
    if (progress <= 0f || progress >= 1f) return
    val y = fig.offset.y + fig.size.height * progress
    val margin = fig.size.width * 0.15f
    drawRect(
        IsitekiColors.White,
        topLeft = Offset(fig.offset.x - margin, y),
        size = Size(fig.size.width + margin * 2, 2.dp.toPx()),
        alpha = 0.7f,
        blendMode = BlendMode.Difference,
    )
}

/**
 * [count] partículas cuadradas en tres órbitas elípticas alrededor de la figura. Todo sale del índice y
 * de [level] (nada aleatorio); [orbit] (0 a 1) las hace girar.
 */
private fun DrawScope.drawParticles(count: Int, level: Int, orbit: Float, fig: Figure) {
    if (count <= 0) return
    val phase = level * 0.137f
    repeat(count) { i ->
        val ring = i % 3
        val direction = if (ring == 1) -1f else 1f
        val angle = 2 * PI.toFloat() * (i.toFloat() / count + phase + direction * orbit)
        val rx = size.width * (0.40f + 0.04f * ring)
        val ry = fig.size.height * 0.06f
        val cy = fig.center.y + (ring - 1) * fig.size.height * 0.22f
        val side = (3 + i % 2).dp.toPx()
        drawRect(
            IsitekiColors.White,
            topLeft = Offset(fig.center.x + rx * cos(angle) - side / 2, cy + ry * sin(angle) - side / 2),
            size = Size(side, side),
            alpha = 0.45f + 0.15f * (i % 4),
        )
    }
}
