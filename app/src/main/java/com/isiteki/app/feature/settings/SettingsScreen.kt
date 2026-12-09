package com.isiteki.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.domain.rules.DEFAULT_BIRTH_YEAR
import com.isiteki.app.domain.rules.GOAL_HOURS_MAX
import com.isiteki.app.domain.rules.GOAL_HOURS_MIN
import com.isiteki.app.domain.rules.GOAL_HOURS_STEP
import com.isiteki.app.domain.rules.LIFE_HORIZON_MAX
import com.isiteki.app.domain.rules.LIFE_HORIZON_MIN
import com.isiteki.app.domain.rules.formatThousands
import com.isiteki.app.domain.rules.futureSelfInput
import com.isiteki.app.domain.rules.profileNameInput
import com.isiteki.app.ui.components.AreaGlyph
import com.isiteki.app.ui.components.BirthDatePickerDialog
import com.isiteki.app.ui.components.HabitEditorSheet
import com.isiteki.app.ui.components.HabitTypeGlyph
import com.isiteki.app.ui.components.IsitekiTextField
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SquareSwitch
import com.isiteki.app.ui.components.SystemNotice
import com.isiteki.app.ui.components.TimePickerDialog
import com.isiteki.app.ui.components.ValuePickerDialog
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlin.math.roundToInt

private val SideMargin = 20.dp
private val HabitRowHeight = 64.dp

/** Qué control está abierto: el mismo que en el onboarding. */
private sealed interface Editing {
    data object Name : Editing
    data object BirthDate : Editing
    data object Horizon : Editing
    data class Future(val area: Area) : Editing
    data object MorningTime : Editing
    data object EveningTime : Editing
}

/**
 * Ajustes (Fase 4, §8): una lista simple con secciones, sin ventanas, para entenderse en 3 segundos.
 * Cada cambio guardado baja la ventana `[ SISTEMA ] Ajuste guardado.`. DEPURACIÓN al final, solo en debug.
 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Editing?>(null) }
    var showArchived by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(title = "AJUSTES")
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xl)) {
                if (state.loaded) {
                    item { Label("TÚ") }
                    item { ValueRow("Nombre", state.name) { editing = Editing.Name } }
                    item { ValueRow("Fecha de nacimiento", state.birthLabel) { editing = Editing.BirthDate } }
                    item { ValueRow("Horizonte de vida", "${state.horizonYears} años") { editing = Editing.Horizon } }

                    item { Label("YO FUTURO") }
                    items(state.futureSelf, key = { "future-${it.area}" }) { item ->
                        FutureRow(item) { editing = Editing.Future(item.area) }
                    }

                    item { Label("HÁBITOS") }
                    item {
                        ReorderableHabits(
                            state.habits,
                            failures = state.reorderFailures,
                            onOpen = viewModel::openHabit,
                            onReorder = viewModel::reorder,
                        )
                    }
                    if (state.archived.isNotEmpty()) {
                        item {
                            ValueRow("Archivados", "${state.archived.size} ${if (showArchived) "▴" else "▾"}") {
                                showArchived = !showArchived
                            }
                        }
                        if (showArchived) {
                            items(state.archived, key = { "archived-${it.id}" }) { habit ->
                                HabitInfo(
                                    habit,
                                    Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.m),
                                    dimmed = true,
                                )
                                Divider()
                            }
                        }
                    }

                    item { Label("AVISOS") }
                    item {
                        ReminderRow("Revisión de la mañana", formatTime(state.reviewTime), state.morningReminder, onTime = {
                            editing = Editing.MorningTime
                        }, onToggle = { viewModel.setMorningReminder(!state.morningReminder) })
                    }
                    item {
                        ReminderRow("Aviso de la noche", formatTime(state.eveningTime), state.eveningReminder, onTime = {
                            editing = Editing.EveningTime
                        }, onToggle = { viewModel.setEveningReminder(!state.eveningReminder) })
                    }

                    item { Label("MODO") }
                    item { SwitchRow("Modo duro", state.hardMode) { viewModel.setHardMode(!state.hardMode) } }

                    item { Label("COMPAÑERO") }
                    item { ValueRow("Vincular", "Disponible pronto", enabled = false) {} }

                    item { Label("ACERCA DE") }
                    item { ValueRow("Versión", state.version, enabled = false) {} }
                }

                state.debug?.let { debug ->
                    debugSection(
                        debug = debug,
                        onTestMode = viewModel::setTestMode,
                        onShift = viewModel::shiftDays,
                        onToday = viewModel::resetSimulatedDate,
                        onScenario = viewModel::loadScenario,
                        onAskReset = viewModel::askReset,
                    )
                }
            }
        }
        SystemNotice(state.notice, onShown = viewModel::onNoticeShown, modifier = Modifier.align(Alignment.TopCenter))
    }

    when (val e = editing) {
        Editing.Name -> TextDialog(state.name, "Tu nombre", KeyboardCapitalization.Words, ::profileNameInput, onDismiss = {
            editing = null
        }) {
            viewModel.setName(it)
        }
        Editing.BirthDate -> BirthDatePickerDialog(
            initial = state.birthDate,
            defaultYear = DEFAULT_BIRTH_YEAR,
            today = state.today,
            onPick = viewModel::setBirthDate,
            onDismiss = { editing = null },
        )
        Editing.Horizon -> ValuePickerDialog(
            values = (LIFE_HORIZON_MIN..LIFE_HORIZON_MAX).toList(),
            selected = state.horizonYears,
            label = { "$it años" },
            onPick = viewModel::setLifeHorizon,
            onDismiss = { editing = null },
        )
        is Editing.Future -> FutureDialog(
            item = state.futureSelf.first { it.area == e.area },
            onDismiss = { editing = null },
            onSave = { phrase, goal -> viewModel.setFutureSelf(e.area, phrase, goal) },
        )
        Editing.MorningTime -> TimePickerDialog(state.reviewTime, viewModel::setReviewTime) { editing = null }
        Editing.EveningTime -> TimePickerDialog(state.eveningTime, viewModel::setEveningTime) { editing = null }
        null -> Unit
    }

    state.editor?.let { editor ->
        HabitEditorSheet(
            editor = editor,
            onChange = viewModel::updateEditor,
            onSave = viewModel::saveEditor,
            onDismiss = viewModel::dismissEditor,
            onAskArchive = viewModel::askArchive,
            onCancelArchive = viewModel::cancelArchive,
            onConfirmArchive = viewModel::confirmArchive,
        )
    }
    state.debug?.takeIf { it.confirmReset }?.let {
        ResetDialog(onConfirm = viewModel::confirmReset, onDismiss = viewModel::cancelReset)
    }
}

// ---- Filas ----

@Composable
private fun Divider() = HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)

@Composable
private fun ValueRow(title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) IsitekiColors.White else IsitekiColors.Muted,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = monoStyle(13), color = if (enabled) IsitekiColors.Secondary else IsitekiColors.Muted, maxLines = 1)
    }
    Divider()
}

@Composable
private fun FutureRow(item: FutureSelf, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = Spacing.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            AreaGlyph(item.area, size = 12.dp)
            Text(
                item.area.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = IsitekiColors.White,
                modifier = Modifier.weight(1f),
            )
            Text("Meta: ${formatThousands(item.goalHours)} h", style = monoStyle(12), color = IsitekiColors.Muted)
        }
        Text(
            item.phrase.ifBlank { "Sin definir" },
            style = MaterialTheme.typography.bodyMedium,
            color = if (item.phrase.isBlank()) IsitekiColors.Muted else IsitekiColors.Secondary,
            maxLines = 2,
        )
    }
    Divider()
}

@Composable
private fun HabitInfo(habit: SettingsHabitUi, modifier: Modifier, dimmed: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            HabitTypeGlyph(habit.type, size = 8.dp, color = if (dimmed) IsitekiColors.Muted else IsitekiColors.White)
            Text(
                habit.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (dimmed) IsitekiColors.Muted else IsitekiColors.White,
                maxLines = 1,
            )
        }
        Text(habit.detail, style = monoStyle(11), color = IsitekiColors.Muted, maxLines = 1)
    }
}

/**
 * Hábitos activos con asa ≡ a la derecha: arrastrarla los reordena. El orden nuevo se guarda al
 * soltar; si el gesto se cancela o no se pudo guardar ([failures] sube), vuelve al último orden
 * guardado ([habits]). Tocar el resto de la fila abre la hoja de editar hábito.
 */
@Composable
private fun ReorderableHabits(
    habits: List<SettingsHabitUi>,
    failures: Int,
    onOpen: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
) {
    var order by remember(habits, failures) { mutableStateOf(habits) }
    // El gesto vive más que una composición: lee siempre la última lista guardada.
    val saved by rememberUpdatedState(habits)
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { HabitRowHeight.toPx() }

    Column(Modifier.fillMaxWidth()) {
        order.forEach { habit ->
            key(habit.id) {
                val dragged = dragging == habit.id
                Column(
                    Modifier
                        .zIndex(if (dragged) 1f else 0f)
                        .graphicsLayer { translationY = if (dragged) offset else 0f }
                        .background(if (dragged) IsitekiColors.Surface else IsitekiColors.Black),
                ) {
                    Row(Modifier.fillMaxWidth().height(HabitRowHeight), verticalAlignment = Alignment.CenterVertically) {
                        HabitInfo(
                            habit,
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(role = Role.Button) { onOpen(habit.id) }
                                .padding(start = SideMargin),
                        )
                        Box(
                            Modifier
                                .size(56.dp, HabitRowHeight)
                                .semantics { contentDescription = "Reordenar ${habit.title}" }
                                .pointerInput(habit.id) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragging = habit.id
                                            offset = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            offset += amount.y
                                            val from = order.indexOfFirst { it.id == habit.id }
                                            val to = (from + (offset / rowPx).roundToInt()).coerceIn(0, order.lastIndex)
                                            if (to != from) {
                                                order = order.toMutableList().apply { add(to, removeAt(from)) }
                                                offset -= (to - from) * rowPx
                                            }
                                        },
                                        onDragEnd = {
                                            dragging = null
                                            offset = 0f
                                            if (order.map { it.id } != saved.map { it.id }) onReorder(order.map { it.id })
                                        },
                                        onDragCancel = {
                                            dragging = null
                                            offset = 0f
                                            order = saved
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("≡", style = monoStyle(20), color = IsitekiColors.Secondary)
                        }
                    }
                    Divider()
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(title: String, time: String, enabled: Boolean, onTime: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(64.dp).padding(end = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(role = Role.Button, onClick = onTime)
                .padding(start = SideMargin, end = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White, modifier = Modifier.weight(1f))
            Text(time, style = monoStyle(16), color = if (enabled) IsitekiColors.White else IsitekiColors.Muted)
        }
        SquareSwitch(checked = enabled, onToggle = onToggle)
    }
    Divider()
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(role = Role.Switch, onClick = onToggle)
            .padding(horizontal = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White, modifier = Modifier.weight(1f))
        SquareSwitch(checked = checked, onToggle = onToggle)
    }
    Divider()
}

// ---- Diálogos ----

@Composable
private fun DialogButton(text: String, primary: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, shape = RectangleShape) {
        Text(text, style = monoStyle(12), color = if (primary && enabled) IsitekiColors.White else IsitekiColors.Secondary)
    }
}

@Composable
private fun TextDialog(
    initial: String,
    placeholder: String,
    capitalization: KeyboardCapitalization,
    filter: (String) -> String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = { IsitekiTextField(text, { text = filter(it) }, placeholder, capitalization = capitalization) },
        confirmButton = {
            DialogButton("GUARDAR", primary = true, enabled = text.isNotBlank()) {
                onSave(text)
                onDismiss()
            }
        },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = onDismiss) },
    )
}

/** Frase del yo futuro y su meta en horas: los mismos campos que el paso 2 del onboarding. */
@Composable
private fun FutureDialog(item: FutureSelf, onDismiss: () -> Unit, onSave: (String, Int) -> Unit) {
    var phrase by remember { mutableStateOf(item.phrase) }
    var goal by remember { mutableIntStateOf(item.goalHours) }
    var pickGoal by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                AreaGlyph(item.area, size = 14.dp)
                Text(item.area.displayName, style = MaterialTheme.typography.titleMedium, color = IsitekiColors.White)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                IsitekiTextField(phrase, { phrase = futureSelfInput(it) }, "Cómo quieres ser dentro de 5 años")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Meta: ${formatThousands(goal)} h", style = monoStyle(12), color = IsitekiColors.Muted)
                    LinkLabel("cambiar", onClick = { pickGoal = true })
                }
            }
        },
        confirmButton = {
            DialogButton("GUARDAR", primary = true) {
                onSave(phrase, goal)
                onDismiss()
            }
        },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = onDismiss) },
    )
    if (pickGoal) {
        ValuePickerDialog(
            values = (GOAL_HOURS_MIN..GOAL_HOURS_MAX step GOAL_HOURS_STEP).toList(),
            selected = goal,
            label = { "${formatThousands(it)} h" },
            onPick = { goal = it },
            onDismiss = { pickGoal = false },
        )
    }
}

// ---- DEPURACIÓN (D-019), al final y solo en debug ----

private fun LazyListScope.debugSection(
    debug: DebugUi,
    onTestMode: (Boolean) -> Unit,
    onShift: (Int) -> Unit,
    onToday: () -> Unit,
    onScenario: (String) -> Unit,
    onAskReset: () -> Unit,
) {
    item { Label("DEPURACIÓN") }
    item { TestModeRow(debug.testMode, enabled = !debug.busy, onToggle = { onTestMode(!debug.testMode) }) }
    if (debug.testMode) {
        item { Label("FECHA SIMULADA") }
        item {
            Text(
                debug.simulatedDate,
                style = monoStyle(14),
                color = IsitekiColors.White,
                modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.s),
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = SideMargin, vertical = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                SmallButton("−1 DÍA", enabled = !debug.busy, modifier = Modifier.weight(1f)) { onShift(-1) }
                SmallButton("+1 DÍA", enabled = !debug.busy, modifier = Modifier.weight(1f)) { onShift(1) }
                SmallButton("VOLVER A HOY", enabled = !debug.busy, modifier = Modifier.weight(1.6f), onClick = onToday)
            }
        }
        item {
            Text(
                debug.status,
                style = monoStyle(12),
                color = IsitekiColors.Secondary,
                modifier = Modifier.padding(horizontal = SideMargin, vertical = Spacing.m),
            )
        }
        item { Label("ESCENARIOS") }
        items(debug.scenarios, key = { it.id }) { scenario ->
            ScenarioRow(scenario, enabled = !debug.busy) { onScenario(scenario.id) }
        }
    } else {
        item { Spacer(Modifier.height(Spacing.s)) }
        item {
            Text(
                "Reiniciar mis datos",
                style = MaterialTheme.typography.bodyLarge,
                color = IsitekiColors.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !debug.busy, role = Role.Button, onClick = onAskReset)
                    .padding(horizontal = SideMargin, vertical = Spacing.l),
            )
            Divider()
        }
    }
    debug.error?.let { error ->
        item { Text(error, style = monoStyle(12), color = IsitekiColors.White, modifier = Modifier.padding(SideMargin)) }
    }
}

@Composable
private fun TestModeRow(active: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(enabled = enabled, role = Role.Switch, onClick = onToggle)
            .semantics { contentDescription = "Modo prueba, ${if (active) "activo" else "apagado"}" }
            .padding(horizontal = SideMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Modo prueba", style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White)
            Text("Otra base de datos. Tus datos reales no se tocan.", style = monoStyle(11), color = IsitekiColors.Muted)
        }
        Spacer(Modifier.width(Spacing.m))
        SquareSwitch(checked = active, onToggle = onToggle, enabled = enabled)
    }
    Divider()
}

@Composable
private fun ScenarioRow(scenario: ScenarioInfo, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = Spacing.m),
    ) {
        Text(scenario.title, style = MaterialTheme.typography.bodyLarge, color = IsitekiColors.White)
        Text(scenario.description, style = monoStyle(11), color = IsitekiColors.Muted)
    }
    Divider()
}

@Composable
private fun SmallButton(text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(44.dp)
            .border(BorderWidth, if (enabled) IsitekiColors.White else IsitekiColors.Line)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = monoStyle(12), color = if (enabled) IsitekiColors.White else IsitekiColors.Muted)
    }
}

@Composable
private fun ResetDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = IsitekiColors.Surface,
        text = {
            Text(
                "¿Borrar todos tus datos y volver a configurar?",
                style = MaterialTheme.typography.bodyLarge,
                color = IsitekiColors.White,
            )
        },
        confirmButton = { DialogButton("BORRAR", primary = true, onClick = onConfirm) },
        dismissButton = { DialogButton("CANCELAR", primary = false, onClick = onDismiss) },
    )
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = monoStyle(12).copy(fontWeight = FontWeight.Bold),
        color = IsitekiColors.Muted,
        modifier = Modifier.padding(start = SideMargin, end = SideMargin, top = Spacing.l, bottom = Spacing.s),
    )
    Divider()
}
