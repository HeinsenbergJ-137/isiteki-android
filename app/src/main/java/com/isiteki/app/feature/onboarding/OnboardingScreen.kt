package com.isiteki.app.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.rules.OnboardingStep
import com.isiteki.app.ui.components.HabitEditorSheet
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.SystemBoot
import com.isiteki.app.ui.components.rememberReduceMotion
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.coroutines.delay

internal val Side = 20.dp
private const val STEP_SLIDE_MS = 200
private const val FINISH_FADE_MS = 400

/** Líneas del arranque del sistema (unos 2 s; un toque lo salta). */
val BootLines = listOf("Usuario nuevo detectado.", "Iniciando configuración.")

/** Onboarding de 7 pasos (Fase 4, D-025): se ve solo la primera vez. */
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    /** Solo en debug: abre Ajustes > DEPURACIÓN. */
    onOpenDebug: (() -> Unit)? = null,
    /** Abre DATOS de Ajustes para restaurar una copia (D-046). */
    onOpenBackup: (() -> Unit)? = null,
    viewModel: OnboardingViewModel = viewModel(factory = OnboardingFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.setNotificationsGranted(notificationsGranted(context))
        onPauseOrDispose { }
    }
    if (state.loading) {
        Box(modifier.fillMaxSize().background(IsitekiColors.Black).padding(Side), contentAlignment = Alignment.Center) {
            state.loadError?.let { message ->
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
                    Text("[$message]", style = monoStyle(12), color = IsitekiColors.White)
                    PrimaryButton("REINTENTAR", onClick = viewModel::retryLoad)
                }
            }
        }
        return
    }
    if (state.showBoot) {
        SystemBoot(BootLines, onDone = viewModel::onBootDone, modifier = modifier)
        return
    }

    // EMPEZAR: un único fundido de 400 ms hacia Hoy.
    val reduceMotion = rememberReduceMotion()
    val alpha by animateFloatAsState(if (state.finished) 0f else 1f, tween(if (reduceMotion) 0 else FINISH_FADE_MS), label = "fin")
    LaunchedEffect(state.finished) {
        if (state.finished) {
            if (!reduceMotion) delay(FINISH_FADE_MS.toLong())
            onFinished()
        }
    }
    BackHandler(enabled = state.step > OnboardingStep.IDENTITY) { viewModel.back() }

    Column(modifier.fillMaxSize().alpha(alpha).background(IsitekiColors.Black).imePadding()) {
        TopBar(state.step, onBack = { viewModel.back() }, onOpenDebug = onOpenDebug)
        StepPager(state, reduceMotion, viewModel, Modifier.weight(1f), onOpenBackup)
        BottomBar(state, onNext = viewModel::next, onSkip = viewModel::skip)
    }

    state.editor?.let { editor ->
        HabitEditorSheet(
            editor = editor,
            onChange = viewModel::updateEditor,
            onSave = viewModel::saveEditor,
            onDismiss = viewModel::dismissEditor,
        )
    }
}

/** El paso actual; al cambiar entra deslizándose en la dirección del avance. */
@Composable
private fun StepPager(
    state: OnboardingUiState,
    reduceMotion: Boolean,
    viewModel: OnboardingViewModel,
    modifier: Modifier,
    onOpenBackup: (() -> Unit)?,
) {
    AnimatedContent(
        targetState = state.step,
        modifier = modifier,
        transitionSpec = {
            val dir = if (state.forward) 1 else -1
            if (reduceMotion) {
                androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
            } else {
                slideInHorizontally(tween(STEP_SLIDE_MS)) { it * dir } togetherWith
                    slideOutHorizontally(tween(STEP_SLIDE_MS)) { -it * dir }
            }
        },
        label = "paso",
    ) { step ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Side, vertical = Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            when (step) {
                OnboardingStep.IDENTITY -> IdentityStep(state, viewModel, onOpenBackup)
                OnboardingStep.FUTURE_SELF -> FutureSelfStep(state, viewModel)
                OnboardingStep.HABITS -> HabitsStep(state, viewModel)
                OnboardingStep.SCHEDULE -> ScheduleStep(state, viewModel)
                OnboardingStep.HARD_MODE -> HardModeStep(state, viewModel)
                OnboardingStep.PARTNER -> PartnerStep()
                OnboardingStep.SUMMARY -> SummaryStep(state, viewModel)
            }
        }
    }
}
