package com.isiteki.app.feature.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.R
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.STREAK_EXPLANATION
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.components.ProgressBar
import com.isiteki.app.ui.components.drawCross
import com.isiteki.app.ui.formatShortDay
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.JetBrainsMono
import com.isiteki.app.ui.theme.SpaceGrotesk
import com.isiteki.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Margen lateral de la pantalla Hoy (Fase 3, §3). */
private val SideMargin = 20.dp

@Composable
fun TodayScreen(
    onOpenSettings: () -> Unit,
    onOpenReview: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TodayViewModel = viewModel(factory = TodayFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(3_000)
            viewModel.onNoticeShown()
        }
    }
    TodayContent(
        state = state,
        actions = TodayActions(
            toggle = viewModel::toggle,
            edit = viewModel::openEditHabit,
            add = viewModel::openNewHabit,
            openSettings = onOpenSettings,
            openYesterday = viewModel::openYesterday,
            closeYesterday = viewModel::closeYesterday,
            openFullReview = {
                viewModel.closeYesterday()
                state.yesterdayDate?.let(onOpenReview)
            },
            openStreakHelp = viewModel::openStreakHelp,
            closeStreakHelp = viewModel::closeStreakHelp,
            microShown = viewModel::onMicroShown,
            fullDayShown = viewModel::onFullDayShown,
        ),
        modifier = modifier,
    )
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
private class TodayActions(
    /** Id, fecha de la lista que se ve y estado deseado. */
    val toggle: (String, LocalDate, Boolean) -> Unit,
    val edit: (String) -> Unit,
    val add: () -> Unit,
    val openSettings: () -> Unit,
    val openYesterday: () -> Unit,
    val closeYesterday: () -> Unit,
    val openFullReview: () -> Unit,
    val openStreakHelp: () -> Unit,
    val closeStreakHelp: () -> Unit,
    val microShown: (Long) -> Unit,
    val fullDayShown: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodayContent(state: TodayUiState, actions: TodayActions, modifier: Modifier = Modifier) {
    val streakScale = remember { Animatable(1f) }
    LaunchedEffect(state.fullDay) {
        if (state.fullDay) {
            streakScale.animateTo(
                1f,
                keyframes {
                    durationMillis = 600
                    1.15f at 300
                },
            )
        }
    }
    Box(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = Spacing.xl)) {
                item { Header(state, actions.openSettings) }
                item { StreakBlock(state, streakScale.value, actions.openStreakHelp) }
                state.yesterdayCount?.let { count ->
                    item { YesterdayRow(count, actions.openYesterday) }
                }
                item { SectionTitle("HOY  ${state.todayCount}", action = "+ AÑADIR", onAction = actions.add) }
                if (!state.loading && state.habits.isEmpty() && state.weekly.isEmpty()) {
                    item { EmptyToday(actions.add) }
                }
                items(state.habits, key = { "d-${it.id}" }) { row ->
                    HabitRow(row, state.micro, onClick = {
                        state.date?.let { actions.toggle(row.id, it, !row.done) }
                    }, onLongClick = { actions.edit(row.id) }, onMicroShown = actions.microShown)
                }
                if (state.weekly.isNotEmpty()) {
                    item { SectionTitle("ESTA SEMANA") }
                    items(state.weekly, key = { "w-${it.id}" }) { row ->
                        HabitRow(row, state.micro, onClick = {
                            state.date?.let { actions.toggle(row.id, it, !row.done) }
                        }, onLongClick = { actions.edit(row.id) }, onMicroShown = actions.microShown)
                    }
                }
                if (state.showEditHint) {
                    item { Hint("Mantén pulsado un hábito para editarlo.") }
                }
                state.notice?.let { notice -> item { Hint(notice) } }
            }
            HoursBar(state)
        }
        FullDayOverlay(state.fullDay, actions.fullDayShown)
    }
    if (state.yesterdayOpen) {
        DaySheet(
            title = "AYER · ${state.yesterdayDate?.let(::formatShortDay).orEmpty()}",
            rows = state.yesterdayHabits,
            micro = state.micro,
            onToggle = { row -> state.yesterdayDate?.let { actions.toggle(row.id, it, !row.done) } },
            onMicroShown = actions.microShown,
            onFullReview = actions.openFullReview,
            onDismiss = actions.closeYesterday,
        )
    }
    if (state.streakHelpOpen) {
        ModalBottomSheet(
            onDismissRequest = actions.closeStreakHelp,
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
}

// ---- Cabecera y racha ----

@Composable
private fun Header(state: TodayUiState, onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = SideMargin, end = Spacing.xs, top = Spacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(top = Spacing.m)) {
            Text(state.header, style = mono(12), color = IsitekiColors.Muted)
            state.hardModeLine?.let {
                Spacer(Modifier.height(Spacing.xs))
                Text(it, style = mono(12), color = IsitekiColors.Secondary)
            }
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = "Ajustes", tint = IsitekiColors.Secondary)
        }
    }
}

@Composable
private fun StreakBlock(state: TodayUiState, scale: Float, onHelp: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.l)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                state.streak.toString(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 72.sp,
                    lineHeight = 76.sp,
                ),
                color = IsitekiColors.White,
                modifier = Modifier.scale(scale),
            )
            Spacer(Modifier.width(Spacing.s))
            Text("DÍAS", style = mono(14), color = IsitekiColors.Muted, modifier = Modifier.padding(bottom = Spacing.m))
        }
        Text(
            "RÉCORD ${state.bestStreak}  ·  ESCUDO ${if (state.shieldAvailable) "◆" else "◇"}",
            style = mono(12),
            color = IsitekiColors.Secondary,
            modifier = Modifier
                .clickable(role = Role.Button, onClickLabel = "Cómo funciona la racha", onClick = onHelp)
                .padding(vertical = Spacing.m),
        )
        state.nudge?.let { Text(it, style = mono(12), color = IsitekiColors.Secondary) }
    }
}

@Composable
private fun YesterdayRow(count: String, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = SideMargin, vertical = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (count.isEmpty()) "AYER · completar" else "AYER  $count · completar",
            style = mono(12),
            color = IsitekiColors.Secondary,
            modifier = Modifier.weight(1f),
        )
        Text("›", style = mono(14), color = IsitekiColors.Secondary)
    }
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
}

@Composable
private fun SectionTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = SideMargin, end = Spacing.s, top = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = mono(12), color = IsitekiColors.Muted, modifier = Modifier.weight(1f))
        if (action != null) {
            Box(
                Modifier
                    .height(48.dp)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = Spacing.m),
                contentAlignment = Alignment.Center,
            ) {
                Text(action, style = mono(12), color = IsitekiColors.White)
            }
        }
    }
    HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
}

@Composable
private fun EmptyToday(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Hoy no tienes hábitos programados.",
            style = MaterialTheme.typography.bodyLarge,
            color = IsitekiColors.Secondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.l))
        PrimaryButton("AÑADIR HÁBITO", onClick = onAdd)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = mono(12), color = IsitekiColors.Muted, modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.m))
}

// ---- Fila de hábito con celebración micro ----

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HabitRow(
    row: HabitRowUi,
    micro: MicroCelebration?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onMicroShown: (Long) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val lit = row.done || row.weeklyMet
    val celebration = micro?.takeIf { it.habitId == row.id }
    LaunchedEffect(celebration?.id) {
        val id = celebration?.id ?: return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        delay(2_000)
        onMicroShown(id)
    }
    Column {
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .combinedClickable(
                        role = Role.Checkbox,
                        onClick = onClick,
                        onLongClick = onLongClick,
                        onLongClickLabel = "Editar",
                    )
                    .semantics { contentDescription = "${row.title}, ${if (row.done) "cumplido" else "pendiente"}" }
                    .padding(horizontal = SideMargin),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HabitCheck(row.type, row.done)
                Spacer(Modifier.width(Spacing.l))
                Column(Modifier.weight(1f)) {
                    Text(
                        row.title,
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = SpaceGrotesk, fontSize = 17.sp),
                        color = if (lit) IsitekiColors.White else IsitekiColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(row.subtitle, style = mono(12), color = IsitekiColors.Muted)
                }
                row.weekly?.let {
                    Spacer(Modifier.width(Spacing.m))
                    Text(it, style = mono(14), color = if (row.weeklyMet) IsitekiColors.White else IsitekiColors.Secondary)
                }
            }
            celebration?.let { FloatingBadge(it.badge, it.id, Modifier.align(Alignment.CenterEnd).padding(end = SideMargin + 56.dp)) }
        }
        celebration?.let {
            Text(
                it.message,
                style = mono(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.padding(start = SideMargin, end = SideMargin, bottom = Spacing.s),
            )
        }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
    }
}

/** Casilla de 28 dp con la forma del tipo; al marcar se rellena con un barrido de izquierda a derecha (250 ms). */
@Composable
private fun HabitCheck(type: HabitType, done: Boolean, size: Dp = 28.dp) {
    val fill by animateFloatAsState(
        targetValue = if (done) 1f else 0f,
        animationSpec = if (done) tween(250, easing = LinearEasing) else snap(),
        label = "check",
    )
    Canvas(Modifier.size(size)) {
        val thin = 1.dp.toPx()
        val thick = 2.dp.toPx()
        val outline = when (type) {
            HabitType.NON_NEGOTIABLE -> thick
            HabitType.ASPIRATIONAL, HabitType.AVOID -> thin
        }
        val color = if (done) IsitekiColors.White else IsitekiColors.Secondary
        drawRect(
            color,
            topLeft = Offset(outline / 2, outline / 2),
            size = Size(this.size.width - outline, this.size.height - outline),
            style = Stroke(outline),
        )
        when (type) {
            HabitType.AVOID -> clipRect(right = this.size.width * fill) { drawCross(IsitekiColors.White, thick, inset = 6.dp.toPx()) }
            else -> clipRect(right = this.size.width * fill) { drawRect(IsitekiColors.White) }
        }
        if (type == HabitType.AVOID && !done) drawCross(IsitekiColors.Line, thin, inset = 6.dp.toPx())
    }
}

/** `+45 min` que sube 24 dp y se desvanece (700 ms). */
@Composable
private fun FloatingBadge(text: String, id: Long, modifier: Modifier = Modifier) {
    val progress = remember(id) { Animatable(0f) }
    LaunchedEffect(id) { progress.animateTo(1f, tween(700)) }
    Text(
        text,
        style = mono(14).copy(fontWeight = FontWeight.Bold),
        color = IsitekiColors.White,
        modifier = modifier
            .offset(y = (-24).dp * progress.value)
            .alpha(1f - progress.value),
    )
}

// ---- Barra de horas del día ----

@Composable
private fun HoursBar(state: TodayUiState) {
    val progress by animateFloatAsState(state.levelProgress, tween(600), label = "level")
    Column(Modifier.fillMaxWidth().background(IsitekiColors.Black)) {
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(state.minutesToday, style = mono(12), color = IsitekiColors.White)
            Spacer(Modifier.width(Spacing.m))
            Text(
                state.levelText,
                style = mono(12),
                color = IsitekiColors.Muted,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        ProgressBar(progress, height = 2.dp)
    }
}

// ---- Celebración media: «DÍA QUE CUENTA» ----

/** 2 s sin bloquear: una línea de brillo baja por la pantalla y el texto aparece y se desvanece solo. */
@Composable
private fun FullDayOverlay(visible: Boolean, onShown: () -> Unit) {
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

// ---- Lista de ayer ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaySheet(
    title: String,
    rows: List<HabitRowUi>,
    micro: MicroCelebration?,
    onToggle: (HabitRowUi) -> Unit,
    onMicroShown: (Long) -> Unit,
    onFullReview: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, shape = RectangleShape, containerColor = IsitekiColors.Black, dragHandle = null) {
        Column(Modifier.padding(bottom = Spacing.xl)) {
            Text(
                title,
                style = mono(12),
                color = IsitekiColors.Muted,
                modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.l),
            )
            HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
            rows.forEach { row -> HabitRow(row, micro, onClick = { onToggle(row) }, onLongClick = null, onMicroShown = onMicroShown) }
            Text(
                "Revisión completa: sueño y momento ›",
                style = mono(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onFullReview)
                    .padding(horizontal = SideMargin, vertical = Spacing.l),
            )
        }
    }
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
