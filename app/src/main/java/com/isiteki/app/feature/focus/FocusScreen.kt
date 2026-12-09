package com.isiteki.app.feature.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.SpaceGrotesk
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.coroutines.delay

private val SideMargin = 20.dp

/**
 * Enfoque (D-032): fondo negro puro, nombre del hábito, cuenta atrás grande, barra de 1 dp y hora de
 * fin. La pantalla se mantiene encendida solo aquí (`FLAG_KEEP_SCREEN_ON` vía `keepScreenOn`).
 */
@Composable
fun FocusScreen(
    onExit: (FocusExit) -> Unit,
    modifier: Modifier = Modifier,
    askFinish: Boolean = false,
    viewModel: FocusViewModel = viewModel(factory = FocusFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    // `TERMINAR` desde la notificación: la hoja se abre una vez (no otra al girar la pantalla).
    var askedFinish by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(askFinish) {
        if (askFinish && !askedFinish) {
            askedFinish = true
            viewModel.askFinish()
        }
    }
    LaunchedEffect(state.exit) { state.exit?.let(onExit) }
    LaunchedEffect(state.gone) { if (state.gone) onExit(FocusExit.Closed()) }
    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(3_000)
            viewModel.onNoticeShown()
        }
    }
    FocusContent(
        state = state,
        actions = FocusActions(viewModel::togglePause, viewModel::extend, viewModel::askFinish, viewModel::done),
        modifier = modifier,
    )
    state.confirm?.let { FinishSheet(it, onDone = viewModel::done, onNo = viewModel::notDone, onDismiss = viewModel::dismissFinish) }
}

private class FocusActions(val pause: () -> Unit, val extend: () -> Unit, val finish: () -> Unit, val done: () -> Unit)

@Composable
private fun FocusContent(state: FocusUiState, actions: FocusActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(IsitekiColors.Black).padding(horizontal = SideMargin, vertical = Spacing.xl)) {
        Text(
            state.title,
            style = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 34.sp),
            color = IsitekiColors.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!state.loading) Countdown(state, actions.done)
        }
        if (!state.loading) BottomButtons(state, actions)
    }
}

/** `24:13`, barra que se llena y `termina a las 07:45`; cumplido, `Tiempo cumplido.` con `HECHO`. */
@Composable
private fun Countdown(state: FocusUiState, onDone: () -> Unit) {
    Text(state.countdown, style = monoStyle(72), color = IsitekiColors.White, maxLines = 1)
    Spacer(Modifier.height(Spacing.l))
    ProgressLine(state.progress)
    Spacer(Modifier.height(Spacing.m))
    Text(if (state.finished) "Tiempo cumplido." else state.endsAt, style = monoStyle(13), color = IsitekiColors.Secondary)
    state.notice?.let {
        Spacer(Modifier.height(Spacing.m))
        Text(it, style = monoStyle(12), color = IsitekiColors.White)
    }
    if (state.finished) {
        Spacer(Modifier.height(Spacing.xl))
        PrimaryButton("HECHO", onClick = onDone, enabled = !state.busy)
    }
}

/** Barra de 1 dp: `Line` de fondo y `White` lo cumplido. */
@Composable
private fun ProgressLine(progress: Float) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(IsitekiColors.Line)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(1.dp).background(IsitekiColors.White))
    }
}

/** `PAUSAR` / `SEGUIR` (o `+5 MIN` si se cumplió) y `TERMINAR`, botones de texto. */
@Composable
private fun BottomButtons(state: FocusUiState, actions: FocusActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        when {
            state.finished -> TextAction("+5 MIN", enabled = !state.busy, onClick = actions.extend)
            state.paused -> TextAction("SEGUIR", enabled = !state.busy, onClick = actions.pause)
            else -> TextAction("PAUSAR", enabled = !state.busy, onClick = actions.pause)
        }
        TextAction("TERMINAR", enabled = !state.busy, onClick = actions.finish)
    }
}

@Composable
private fun TextAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = monoStyle(14), color = if (enabled) IsitekiColors.White else IsitekiColors.Muted)
    }
}

/** `TERMINAR`: `Llevas 18 min. ¿Lo marcas como hecho?` con `HECHO` y `NO`. Sin reproches. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishSheet(text: String, onDone: () -> Unit, onNo: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, shape = RectangleShape, containerColor = IsitekiColors.Surface, dragHandle = null) {
        Column(
            Modifier.padding(horizontal = SideMargin, vertical = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Text(text, style = monoStyle(14), color = IsitekiColors.White)
            PrimaryButton("HECHO", onClick = onDone)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextAction("NO", enabled = true, onClick = onNo)
            }
        }
    }
}
