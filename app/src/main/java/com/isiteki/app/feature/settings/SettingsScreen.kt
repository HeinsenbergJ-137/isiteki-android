package com.isiteki.app.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.isiteki.app.navigation.Routes
import com.isiteki.app.ui.components.HabitEditorSheet
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SystemNotice
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing

/**
 * Ajustes (Fase 4, §8): una lista simple con secciones, sin ventanas, para entenderse en 3 segundos.
 * Cada cambio guardado baja la ventana `[ SISTEMA ] Ajuste guardado.`. DEPURACIÓN al final, solo en debug.
 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, modifier: Modifier = Modifier, focus: String? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Editing?>(null) }
    // Llegar con una fila pedida (VIDA → `PONER FECHA`) la abre una sola vez, con los datos ya cargados.
    var focusHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.loaded) {
        if (state.loaded && !focusHandled && focus == Routes.SETTINGS_FOCUS_BIRTH) editing = Editing.BirthDate
        if (state.loaded) focusHandled = true
    }
    var showArchived by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Al volver de los ajustes del sistema, «Avisos puntuales» pudo cambiar.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshExactAlarms()
        onPauseOrDispose {}
    }

    Box(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(title = "AJUSTES")
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xl)) {
                if (state.loaded) {
                    profileSections(state, onEdit = { editing = it })
                    habitsSection(
                        state,
                        showArchived = showArchived,
                        onToggleArchived = { showArchived = !showArchived },
                        onOpen = viewModel::openHabit,
                        onReorder = viewModel::reorder,
                    )
                    remindersSections(
                        state,
                        onEdit = { editing = it },
                        onMorningReminder = viewModel::setMorningReminder,
                        onEveningReminder = viewModel::setEveningReminder,
                        onHabitAlarms = viewModel::setHabitAlarms,
                        onExactAlarms = { openExactAlarmSettings(context) },
                        onHardMode = viewModel::setHardMode,
                        onSounds = viewModel::setSounds,
                    )
                }

                state.debug?.let { debug ->
                    debugSection(
                        debug = debug,
                        onTestMode = viewModel::setTestMode,
                        onShift = viewModel::shiftDays,
                        onToday = viewModel::resetSimulatedDate,
                        onScenario = viewModel::loadScenario,
                        onAskReset = viewModel::askReset,
                        onFireReminder = viewModel::fireNextReminder,
                        onToggleReminders = viewModel::toggleReminders,
                    )
                }
            }
        }
        SystemNotice(state.notice, onShown = viewModel::onNoticeShown, modifier = Modifier.align(Alignment.TopCenter))
    }
    SettingsOverlays(state, viewModel, editing, onDismissEditing = { editing = null })
}

/** Lo que se abre encima de la lista: el editor de un valor, la hoja del hábito y el reinicio. */
@Composable
private fun SettingsOverlays(state: SettingsUiState, viewModel: SettingsViewModel, editing: Editing?, onDismissEditing: () -> Unit) {
    editing?.let { e ->
        EditingDialog(
            editing = e,
            state = state,
            actions = EditingActions(
                onName = viewModel::setName,
                onBirthDate = viewModel::setBirthDate,
                onHorizon = viewModel::setLifeHorizon,
                onFutureSelf = viewModel::setFutureSelf,
                onReviewTime = viewModel::setReviewTime,
                onEveningTime = viewModel::setEveningTime,
            ),
            onDismiss = onDismissEditing,
        )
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

/** Abre «Alarmas y recordatorios» de la app (Android 12+; antes no hace falta permiso). */
private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val request = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())
    try {
        context.startActivity(request)
    } catch (_: ActivityNotFoundException) {
        // Algunos fabricantes no tienen esa pantalla: la ficha de la app lleva al mismo permiso.
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
    }
}

// ---- Secciones ----

private fun LazyListScope.profileSections(state: SettingsUiState, onEdit: (Editing) -> Unit) {
    item { Label("TÚ") }
    item { ValueRow("Nombre", state.name) { onEdit(Editing.Name) } }
    item { ValueRow("Fecha de nacimiento", state.birthLabel) { onEdit(Editing.BirthDate) } }
    item { ValueRow("Horizonte de vida", "${state.horizonYears} años") { onEdit(Editing.Horizon) } }

    item { Label("YO FUTURO") }
    items(state.futureSelf, key = { "future-${it.area}" }) { item ->
        FutureRow(item) { onEdit(Editing.Future(item.area)) }
    }
}

private fun LazyListScope.habitsSection(
    state: SettingsUiState,
    showArchived: Boolean,
    onToggleArchived: () -> Unit,
    onOpen: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
) {
    item { Label("HÁBITOS") }
    item {
        ReorderableHabits(
            state.habits,
            failures = state.reorderFailures,
            onOpen = onOpen,
            onReorder = onReorder,
        )
    }
    if (state.archived.isNotEmpty()) {
        item {
            ValueRow("Archivados", "${state.archived.size} ${if (showArchived) "▴" else "▾"}", onClick = onToggleArchived)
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
}

private fun LazyListScope.remindersSections(
    state: SettingsUiState,
    onEdit: (Editing) -> Unit,
    onMorningReminder: (Boolean) -> Unit,
    onEveningReminder: (Boolean) -> Unit,
    onHabitAlarms: (Boolean) -> Unit,
    onExactAlarms: () -> Unit,
    onHardMode: (Boolean) -> Unit,
    onSounds: (Boolean) -> Unit,
) {
    item { Label("AVISOS") }
    item {
        ReminderRow("Revisión de la mañana", formatTime(state.reviewTime), state.morningReminder, onTime = {
            onEdit(Editing.MorningTime)
        }, onToggle = { onMorningReminder(!state.morningReminder) })
    }
    item {
        ReminderRow("Aviso de la noche", formatTime(state.eveningTime), state.eveningReminder, onTime = {
            onEdit(Editing.EveningTime)
        }, onToggle = { onEveningReminder(!state.eveningReminder) })
    }
    item { SwitchRow("Avisos de hábitos", state.habitAlarms) { onHabitAlarms(!state.habitAlarms) } }
    // Sin «Avisos puntuales» los avisos suenan en una ventana de 10 min (D-029).
    if (!state.exactAlarms) item { ValueRow("Avisos puntuales", "NO ›", onClick = onExactAlarms) }

    item { Label("MODO") }
    item { SwitchRow("Modo duro", state.hardMode) { onHardMode(!state.hardMode) } }
    item { SwitchRow("Sonidos", state.sounds) { onSounds(!state.sounds) } }

    item { Label("COMPAÑERO") }
    item { ValueRow("Vincular", "Disponible pronto", enabled = false) {} }

    item { Label("ACERCA DE") }
    item { ValueRow("Versión", state.version, enabled = false) {} }
}
