package com.isiteki.app.feature.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.SpaceGrotesk
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---- Celebración mediana: «DÍA QUE CUENTA» (primer hábito del día, D-030) ----

/** 2 s sin bloquear: una línea de brillo baja por la pantalla y el texto aparece y se desvanece solo. */
@Composable
internal fun FullDayOverlay(visible: Boolean, onShown: () -> Unit) {
    if (!visible) return
    val sweep = remember { Animatable(0f) }
    val text = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { sweep.animateTo(1f, tween(1_400, easing = LinearEasing)) }
        text.animateTo(1f, tween(400))
        delay(1_200)
        text.animateTo(0f, tween(400))
        onShown()
    }
    // Sin modificadores de entrada: los toques pasan a la pantalla de debajo.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .offset(y = maxHeight * sweep.value)
                .alpha(1f - sweep.value * 0.6f)
                .background(IsitekiColors.Glow),
        )
        Text(
            "DÍA QUE CUENTA",
            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 28.sp),
            color = IsitekiColors.White,
            modifier = Modifier.align(Alignment.Center).alpha(text.value),
        )
    }
}
