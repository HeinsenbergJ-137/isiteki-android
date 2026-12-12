package com.isiteki.app.feature.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.rules.STREAK_EXPLANATION
import com.isiteki.app.ui.components.HabitEditorSheet
import com.isiteki.app.ui.components.SystemNotice
import com.isiteki.app.ui.components.SystemNoticeUi
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.JetBrainsMono
import com.isiteki.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Margen lateral de la pantalla Hoy (Fase 3, §3). */
internal val SideMargin = 20.dp

/** Id del aviso que deja otra pantalla al volver: uno a la vez, se consume al mostrarse. */
private const val RESULT_NOTICE_ID = 1L

@Composable
fun TodayScreen(
    onOpenSettings: () -> Unit,
    onOpenReview: (LocalDate) -> Unit,
    onOpenPlan: (LocalDate) -> Unit,
    onOpenMonth: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenFocus: () -> Unit,
    resultNotice: String?,
    onResultNoticeShown: () -> Unit,
    focusDone: Pair<String, LocalDate>?,
    onFocusDoneHandled: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TodayViewModel = viewModel(factory = TodayFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TodayEffects(state, viewModel, onOpenFocus, focusDone, onFocusDoneHandled)
    TodayContent(
        state = state,
        actions = TodayActions(
            toggle = viewModel::toggle,
            openSolo = viewModel::openSolo,
            openMonth = onOpenMonth,
            openTasks = onOpenTasks,
            openSettings = onOpenSettings,
            openFullReview = onOpenReview,
            openPlan = onOpenPlan,
            openFocus = onOpenFocus,
            toggleSkipped = viewModel::toggleSkippedList,
            restore = viewModel::restore,
            openStreakHelp = viewModel::openStreakHelp,
            closeStreakHelp = viewModel::closeStreakHelp,
            microShown = viewModel::onMicroShown,
            microHaptic = viewModel::onMicroHaptic,
            fullDayShown = viewModel::onFullDayShown,
            dayCountsShown = viewModel::onDayCountsShown,
            dismissLowMood = viewModel::dismissLowMoodCard,
        ),
        modifier = modifier,
    )
    SystemNotice(state.celebrationNotice, onShown = viewModel::onCelebrationNoticeShown)
    SystemNotice(resultNotice?.let { SystemNoticeUi(RESULT_NOTICE_ID, it) }, onShown = { onResultNoticeShown() })
    TodaySheets(state, viewModel)
}

/** Efectos de un solo uso: aviso, abrir el enfoque y celebrar su `HECHO` (D-032). */
@Composable
private fun TodayEffects(
    state: TodayUiState,
    viewModel: TodayViewModel,
    onOpenFocus: () -> Unit,
    focusDone: Pair<String, LocalDate>?,
    onFocusDoneHandled: () -> Unit,
) {
    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(3_000)
            viewModel.onNoticeShown()
        }
    }
    LaunchedEffect(state.openFocus) {
        if (state.openFocus) {
            viewModel.onFocusOpened()
            onOpenFocus()
        }
    }
    // `HECHO` en el enfoque ya registró: se celebra aquí, como un toque en la fila (D-032).
    LaunchedEffect(focusDone) {
        focusDone?.let { (habitId, date) ->
            onFocusDoneHandled()
            viewModel.onFocusLogged(habitId, date)
        }
    }
}

/** Hojas abiertas: «Solo hoy» y la edición del hábito. */
@Composable
private fun TodaySheets(state: TodayUiState, viewModel: TodayViewModel) {
    state.solo?.let { solo ->
        SoloTodaySheet(
            solo = solo,
            actions = SoloActions(
                time = viewModel::setSoloTime,
                minutes = viewModel::setSoloMinutes,
                toggleSkip = viewModel::toggleSoloSkip,
                edit = viewModel::editFromSolo,
                dismiss = viewModel::closeSolo,
                focus = viewModel::startFocus,
            ),
        )
    }
    state.editor?.let { editor ->
        HabitEditorSheet(
            editor = editor,
            onChange = viewModel::updateDraft,
            onSave = viewModel::saveEditor,
            onDismiss = viewModel::dismissEditor,
            onAskArchive = viewModel::askArchive,
            onCancelArchive = viewModel::cancelArchive,
            onConfirmArchive = viewModel::confirmArchive,
        )
    }
}

/** Eventos de la pantalla: la UI solo los reenvía. */
internal class TodayActions(
    /** Id, fecha de la lista que se ve, estado deseado y si viene de la pestaña AYER. */
    val toggle: (String, LocalDate, Boolean, Boolean) -> Unit,
    /** Toque en el nombre de un hábito de HOY: hoja «Solo hoy». */
    val openSolo: (String) -> Unit,
    /** `IR A MES` del estado vacío: los hábitos se gestionan en Mes (D-031). */
    val openMonth: () -> Unit,
    /** Bloque de tareas de Hoy: abre la pestaña TAREAS (D-041). */
    val openTasks: () -> Unit,
    val openSettings: () -> Unit,
    /** Abre la revisión del día que muestra la pestaña AYER (capturado al pintarla). */
    val openFullReview: (LocalDate) -> Unit,
    /** Abre el plan del día (hoy o mañana). */
    val openPlan: (LocalDate) -> Unit,
    /** Franja del enfoque en curso: abre su pantalla (D-032). */
    val openFocus: () -> Unit,
    val toggleSkipped: () -> Unit,
    val restore: (String) -> Unit,
    val openStreakHelp: () -> Unit,
    val closeStreakHelp: () -> Unit,
    val microShown: (Long) -> Unit,
    val microHaptic: (Long) -> Unit,
    val fullDayShown: () -> Unit,
    val dayCountsShown: () -> Unit,
    /** `ENTENDIDO` en la tarjeta de ánimo bajo sostenido (D-037). */
    val dismissLowMood: () -> Unit = {},
)

@Composable
private fun TodayContent(state: TodayUiState, actions: TodayActions, modifier: Modifier = Modifier) {
    val streakFx = rememberStreakFx(state.fullDay, actions.fullDayShown)
    val pager = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    Box(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        Column(Modifier.fillMaxSize()) {
            state.focusStrip?.let { FocusStrip(it, actions.openFocus) }
            Header(state, actions.openSettings)
            DayTabs(
                selected = pager.currentPage,
                yesterdayDot = state.yesterdayDot,
                onSelect = { page -> scope.launch { pager.animateScrollToPage(page) } },
            )
            HorizontalPager(state = pager, modifier = Modifier.weight(1f), verticalAlignment = Alignment.Top) { page ->
                if (page == TAB_TODAY) {
                    TodayPage(state, actions, streakFx)
                } else {
                    YesterdayPage(state, actions)
                }
            }
            HoursBar(state)
        }
        FullDayOverlay(state.dayCounts, actions.dayCountsShown)
    }
    if (state.streakHelpOpen) StreakHelpSheet(actions.closeStreakHelp)
}

/** Hoja con la explicación de la racha. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StreakHelpSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        dragHandle = null,
    ) {
        Column(
            Modifier.padding(horizontal = SideMargin, vertical = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            STREAK_EXPLANATION.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White)
            }
        }
    }
}

/** Día completo (D-030): el número de la racha crece un instante y una franja de brillo lo recorre. */
@Composable
private fun rememberStreakFx(fullDay: Boolean, onShown: () -> Unit): StreakFx {
    val streakScale = remember { Animatable(1f) }
    val streakGlow = remember { Animatable(0f) }
    LaunchedEffect(fullDay) {
        if (fullDay) {
            launch {
                streakScale.animateTo(
                    1f,
                    keyframes {
                        durationMillis = 600
                        1.15f at 300
                    },
                )
            }
            streakGlow.snapTo(0f)
            streakGlow.animateTo(1f, tween(900, easing = LinearEasing))
            onShown()
        }
    }
    return StreakFx(streakScale.value, streakGlow.value)
}

/** JetBrains Mono a [size] sp. */
@Composable
internal fun mono(
    size: Int,
) = MaterialTheme.typography.labelMedium.copy(
    fontFamily = JetBrainsMono,
    fontSize = size.sp,
    lineHeight = (
        size +
            4
        ).sp,
    letterSpacing = 0.5.sp,
)
