package com.isiteki.app.feature.milestone

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.rules.MILESTONE_VIBRATION_MS
import com.isiteki.app.ui.components.PresentSilhouette
import com.isiteki.app.ui.components.SystemWindow
import com.isiteki.app.ui.components.rememberReduceMotion
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.SpaceGrotesk
import com.isiteki.app.ui.theme.Spacing
import kotlin.random.Random
import kotlinx.coroutines.delay

// Celebración grande (D-034): pantalla completa, glitch de 400 ms, ventana de sistema `HITO` con la
// silueta y los textos, y `Toca para continuar`. La única que bloquea: solo se cierra con un toque.

private const val GLITCH_MS = 400
private const val GLITCH_FRAMES = 10
private const val ENTER_MS = 600

/** Antes de esto un toque no cierra: el dedo que marcó el hábito no se la salta sin verla. */
private const val TAP_GUARD_MS = 900L

/** Capa de la celebración grande, encima de cualquier pantalla. Nada si no hay ningún hito pendiente. */
@Composable
fun MilestoneOverlay(modifier: Modifier = Modifier, viewModel: MilestoneViewModel = viewModel(factory = MilestoneFeature.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current = state.current ?: return
    val context = LocalContext.current
    LaunchedEffect(current.key) {
        // Sonido (en el ViewModel) y vibración, una sola vez por hito mostrado.
        if (current.announce) {
            vibrateMilestone(context)
            viewModel.onAnnounced(current.key)
        }
    }
    // Solo se cierra con un toque: atrás no hace nada mientras se ve.
    BackHandler {}
    CelebrationContent(current, onTap = viewModel::dismiss, modifier)
}

@Composable
private fun CelebrationContent(c: CelebrationUi, onTap: () -> Unit, modifier: Modifier) {
    val still = rememberReduceMotion()
    var glitching by remember(c.key) { mutableStateOf(!still) }
    var tappable by remember(c.key) { mutableStateOf(false) }
    LaunchedEffect(c.key) {
        delay(TAP_GUARD_MS)
        tappable = true
    }
    Box(
        modifier
            .fillMaxSize()
            .background(IsitekiColors.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (tappable) onTap() },
    ) {
        if (glitching) {
            Glitch(c.key, onDone = { glitching = false })
        } else {
            MilestoneWindow(c, still, Modifier.align(Alignment.Center))
        }
        Text(
            "Toca para continuar",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = IsitekiColors.Muted,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = Spacing.xxl),
        )
    }
}

/**
 * Glitch de 400 ms: franjas horizontales desplazadas y ruido blanco, sin colores. Cambia en
 * [GLITCH_FRAMES] fotogramas; cada uno sale de su número (no de un azar distinto en cada pintado).
 */
@Composable
private fun Glitch(key: String, onDone: () -> Unit) {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.animateTo(1f, tween(GLITCH_MS, easing = LinearEasing))
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) {
        val frame = (progress.value * GLITCH_FRAMES).toInt()
        val random = Random(frame * 7_919 + 17)
        repeat(14) {
            val h = (2 + random.nextInt(18)).dp.toPx()
            val y = random.nextFloat() * size.height
            val shift = (random.nextFloat() - 0.5f) * 120.dp.toPx()
            drawRect(
                IsitekiColors.White,
                topLeft = Offset(shift, y),
                size = Size(size.width, h),
                alpha = 0.1f + 0.6f * random.nextFloat(),
            )
        }
        val dot = 2.dp.toPx()
        repeat(400) {
            drawRect(
                IsitekiColors.White,
                topLeft = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height),
                size = Size(dot, dot),
                alpha = random.nextFloat(),
            )
        }
    }
}

/** Ventana `HITO`: la silueta entra con un brillo fuerte; debajo, el texto principal y el secundario. */
@Composable
private fun MilestoneWindow(c: CelebrationUi, still: Boolean, modifier: Modifier) {
    val enter = remember(c.key) { Animatable(if (still) 1f else 0f) }
    // Las partículas que desbloquea el nivel aparecen cuando la silueta ya está.
    var particlesIn by remember(c.key) { mutableStateOf(still || !c.newParticles) }
    LaunchedEffect(c.key) {
        enter.animateTo(1f, tween(ENTER_MS))
        particlesIn = true
    }
    SystemWindow(modifier.fillMaxWidth().padding(horizontal = Spacing.xl), label = "HITO") {
        PresentSilhouette(
            level = c.level,
            particles = if (particlesIn) c.particles else 0,
            halo = c.halo,
            glow = 1f,
            glowRadius = 24.dp,
            animate = !still,
            modifier = Modifier.fillMaxWidth().height(220.dp).alpha(enter.value),
        )
        Spacer(Modifier.height(Spacing.xl))
        Text(
            c.title,
            style = MaterialTheme.typography.displayMedium.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp),
            color = IsitekiColors.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(Spacing.s))
        Text(
            c.detail,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
            color = IsitekiColors.Secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.s))
    }
}

/** Vibración de 3 pulsos (40, pausa 60, 40, pausa 60, 120 ms; D-034). */
private fun vibrateMilestone(context: Context) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }
    if (vibrator?.hasVibrator() != true) return
    // `createWaveform` empieza por una espera: se antepone un 0.
    vibrator.vibrate(VibrationEffect.createWaveform((listOf(0L) + MILESTONE_VIBRATION_MS).toLongArray(), -1))
}
