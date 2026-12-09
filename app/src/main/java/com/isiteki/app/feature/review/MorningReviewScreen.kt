package com.isiteki.app.feature.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.rules.MOOD_MAX
import com.isiteki.app.domain.rules.MOOD_MIN
import com.isiteki.app.ui.components.DoneBox
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SectionLabel
import com.isiteki.app.ui.components.SelectChip
import com.isiteki.app.ui.components.SystemNotice
import com.isiteki.app.ui.components.SystemNoticeUi
import com.isiteki.app.ui.label
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate

private val QuickSleep = listOf(5f, 6f, 7f, 8f, 9f)

/** Revisión matutina de ayer: corrección de registros + sueño + lo mejor del día, y una sola confirmación. */
@Composable
fun MorningReviewScreen(
    onClose: () -> Unit,
    onPlan: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MorningReviewViewModel = viewModel(factory = ReviewFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    val next = { state.planNext?.let(onPlan) ?: onClose() }
    LaunchedEffect(state.phase) {
        if (state.phase == ReviewPhase.CONFIRMED) {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            // Con línea tras la revisión (D-036), se pasa al plan o a Hoy cuando se va.
            if (state.afterLine == null) {
                delay(700)
                next()
            }
        }
    }
    Box(modifier.fillMaxSize()) {
        ReviewBody(state, viewModel, onClose)
        val line = state.afterLine?.takeIf { state.phase == ReviewPhase.CONFIRMED }
        SystemNotice(
            line?.let { SystemNoticeUi(AFTER_LINE_ID, it) },
            onShown = { next() },
            modifier = Modifier.align(Alignment.TopCenter),
            visibleMillis = AFTER_LINE_MS,
        )
    }
}

/** La línea tras confirmar se queda 3 s (D-036). */
private const val AFTER_LINE_MS = 3_000L
private const val AFTER_LINE_ID = 1L

@Composable
private fun ReviewBody(state: ReviewUiState, viewModel: MorningReviewViewModel, onClose: () -> Unit) {
    MorningReviewContent(
        state = state,
        onToggle = viewModel::toggle,
        onSetSleep = viewModel::setSleep,
        onAdjustSleep = viewModel::adjustSleep,
        onMomentChange = viewModel::setMoment,
        onSetMood = viewModel::setMood,
        onConfirm = viewModel::confirm,
        onClose = onClose,
    )
}

/** Callbacks del editor de la revisión; agrupados para no arrastrar cinco lambdas por cada nivel. */
private class EditorActions(
    val onToggle: (String) -> Unit,
    val onSetSleep: (Float) -> Unit,
    val onAdjustSleep: (Float) -> Unit,
    val onMomentChange: (String) -> Unit,
    val onSetMood: (Int) -> Unit,
)

@Composable
private fun MorningReviewContent(
    state: ReviewUiState,
    onToggle: (String) -> Unit,
    onSetSleep: (Float) -> Unit,
    onAdjustSleep: (Float) -> Unit,
    onMomentChange: (String) -> Unit,
    onSetMood: (Int) -> Unit,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val actions = EditorActions(
        onToggle = { id ->
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onToggle(id)
        },
        onSetSleep = onSetSleep,
        onAdjustSleep = onAdjustSleep,
        onMomentChange = onMomentChange,
        onSetMood = onSetMood,
    )
    Column(
        modifier
            .fillMaxSize()
            .background(IsitekiColors.Black)
            .imePadding(),
    ) {
        ScreenHeader(title = "Revisión")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl),
        ) {
            Spacer(Modifier.height(Spacing.m))
            SectionLabel("// AYER · ${state.targetLabel}")
            when (state.phase) {
                ReviewPhase.LOADING -> SectionLabel("// CARGANDO…")
                ReviewPhase.EDITING, ReviewPhase.SAVING -> Editor(state, actions)
                ReviewPhase.CONFIRMED -> Closed("REVISIÓN GUARDADA", "// AYER QUEDA CERRADO", onClose)
                ReviewPhase.EXPIRED -> Closed(
                    "REVISIÓN EXPIRADA",
                    "// LA VENTANA DE 2 DÍAS SE CERRÓ CON LA PANTALLA ABIERTA. NO SE GUARDÓ NADA.",
                    onClose,
                )
                ReviewPhase.ALREADY_DONE -> Closed("REVISIÓN YA HECHA", "// AYER YA ESTÁ CERRADO", onClose)
                ReviewPhase.NOT_APPLICABLE -> Closed("SIN REVISIÓN", "// NO HAY NADA QUE REVISAR DE ESE DÍA", onClose)
            }
        }
        if (state.phase == ReviewPhase.EDITING || state.phase == ReviewPhase.SAVING) {
            ConfirmBar(state, onConfirm)
        }
    }
}

/** Confirmación fija abajo: a 1 toque aunque haya 5 misiones, sueño y lo mejor del día (< 30 s). */
@Composable
private fun ConfirmBar(state: ReviewUiState, onConfirm: () -> Unit) {
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    Column(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.m)) {
        state.error?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = IsitekiColors.White)
            Spacer(Modifier.height(Spacing.s))
        }
        PrimaryButton(
            text = if (state.phase == ReviewPhase.SAVING) "GUARDANDO…" else "CONFIRMAR REVISIÓN",
            onClick = onConfirm,
            enabled = state.canConfirm,
        )
        Spacer(Modifier.height(Spacing.xs))
        SectionLabel("// SOLO CUENTAN LOS HÁBITOS. AL CONFIRMAR, AYER SE CIERRA.")
    }
}

@Composable
private fun Editor(state: ReviewUiState, actions: EditorActions) {
    MoodRow(state.mood, actions.onSetMood)
    Spacer(Modifier.height(Spacing.xl))
    SectionLabel("// 01 MISIONES DE AYER")
    Spacer(Modifier.height(Spacing.s))
    if (state.items.isEmpty()) {
        SectionLabel("// SIN MISIONES PROGRAMADAS AYER")
    }
    state.items.forEach { item ->
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Checkbox) { actions.onToggle(item.id) }
                .padding(vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HabitTypeGlyph(item.type, color = if (item.done) IsitekiColors.White else IsitekiColors.Secondary)
            Spacer(Modifier.width(Spacing.l))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (item.done) IsitekiColors.White else IsitekiColors.Secondary,
                )
                SectionLabel("${item.areaLabel} · ${item.type.label()}")
            }
            DoneBox(item.done)
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }

    Spacer(Modifier.height(Spacing.xl))
    SectionLabel("// 02 HORAS DE SUEÑO (OPCIONAL)")
    Spacer(Modifier.height(Spacing.s))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        QuickSleep.forEach { h ->
            SelectChip("${h.toInt()}", selected = state.sleepHours == h, onClick = { actions.onSetSleep(h) })
        }
    }
    Spacer(Modifier.height(Spacing.s))
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectChip("−0.5", selected = false, onClick = { actions.onAdjustSleep(-0.5f) })
        Spacer(Modifier.width(Spacing.l))
        Text(
            state.sleepLabel,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MaterialTheme.typography.labelLarge.fontFamily),
            color = IsitekiColors.White,
        )
        Spacer(Modifier.width(Spacing.l))
        SelectChip("+0.5", selected = false, onClick = { actions.onAdjustSleep(0.5f) })
    }

    Spacer(Modifier.height(Spacing.xl))
    SectionLabel("// 03 LO MEJOR DEL DÍA (1 LÍNEA, OPCIONAL)")
    Spacer(Modifier.height(Spacing.s))
    IsitekiTextField(value = state.moment, onValueChange = actions.onMomentChange, placeholder = "Lo mejor de ayer")

    Spacer(Modifier.height(Spacing.xl))
}

/**
 * `¿Cómo estás hoy?` (D-035), obligatorio para confirmar: 5 cuadrados de 44 dp (`1` a `5`, sin esquinas
 * redondeadas) con `fatal` y `genial` bajo el 1 y el 5. Un toque elige (relleno blanco).
 */
@Composable
private fun MoodRow(mood: Int?, onSetMood: (Int) -> Unit) {
    Spacer(Modifier.height(Spacing.xl))
    Text("¿Cómo estás hoy?", style = MaterialTheme.typography.titleMedium, color = IsitekiColors.White)
    Spacer(Modifier.height(Spacing.m))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        (MOOD_MIN..MOOD_MAX).forEach { value ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MoodSquare(value, selected = mood == value, onClick = { onSetMood(value) })
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    when (value) {
                        MOOD_MIN -> "fatal"
                        MOOD_MAX -> "genial"
                        else -> ""
                    },
                    style = monoStyle(11),
                    color = IsitekiColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun MoodSquare(value: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .background(if (selected) IsitekiColors.White else IsitekiColors.Black)
            .border(BorderWidth, if (selected) IsitekiColors.White else IsitekiColors.Secondary)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("$value", style = monoStyle(14), color = if (selected) IsitekiColors.Black else IsitekiColors.White)
    }
}

@Composable
private fun Closed(title: String, detail: String, onClose: () -> Unit) {
    Spacer(Modifier.height(Spacing.xxl))
    Text(title, style = MaterialTheme.typography.headlineSmall, color = IsitekiColors.White)
    Spacer(Modifier.height(Spacing.s))
    SectionLabel(detail)
    Spacer(Modifier.height(Spacing.xxl))
    PrimaryButton(text = "VOLVER A HOY", onClick = onClose)
}
