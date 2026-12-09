package com.isiteki.app.feature.month

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.ui.components.HabitEditorSheet
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SystemNotice
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** Eventos de la pantalla Mes, para que las partes no reciban el ViewModel. */
internal class MonthActions(
    val onTab: (MonthTab) -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onPrepare: (YearMonth) -> Unit,
    val onMantra: (YearMonth, String) -> Unit,
    val onGoal: (Int) -> Unit,
    val onOpenDay: (Int) -> Unit,
    val onOpenHabitSheet: (String) -> Unit,
    val onBestOfDay: (LocalDate, String) -> Unit,
    val onOpenHabit: (String) -> Unit,
    val onNewHabit: () -> Unit,
    val onReorder: (List<String>) -> Unit,
    val onSetBirthDate: () -> Unit,
)

/**
 * Mes (D-031). [onPrepare] abre «Prepara el mes» (etapa 3) y [onSetBirthDate] la fila de la fecha
 * de nacimiento en Ajustes.
 */
@Composable
fun MonthScreen(
    onPrepare: (YearMonth) -> Unit,
    onSetBirthDate: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MonthViewModel = viewModel(factory = MonthFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = MonthActions(
        onTab = viewModel::selectTab,
        onPrevious = viewModel::previousMonth,
        onNext = viewModel::nextMonth,
        onPrepare = onPrepare,
        onMantra = viewModel::saveMantra,
        onGoal = viewModel::toggleGoal,
        onOpenDay = viewModel::openDay,
        onOpenHabitSheet = viewModel::openHabitSheet,
        onBestOfDay = viewModel::saveBestOfDay,
        onOpenHabit = viewModel::openHabit,
        onNewHabit = viewModel::openNewHabit,
        onReorder = viewModel::reorder,
        onSetBirthDate = onSetBirthDate,
    )
    Box(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        MonthContent(state, actions)
        SystemNotice(state.notice, onShown = viewModel::onNoticeShown, modifier = Modifier.align(Alignment.TopCenter))
    }
    MonthOverlays(state, viewModel)
}

@Composable
private fun MonthContent(state: MonthUiState, actions: MonthActions) {
    var showArchived by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "Mes")
        MonthTabs(state.tab, actions.onTab)
        if (state.loading) return@Column
        when (state.tab) {
            MonthTab.LIFE -> LifeView(state.life, actions.onSetBirthDate)
            MonthTab.MONTH -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxl)) {
                monthTop(state, actions)
                item(key = "grid") { MonthGrid(state, actions.onOpenDay, actions.onOpenHabitSheet) }
                bestOfDaySection(state.bestOfDay, actions.onBestOfDay)
                habitsSection(state, showArchived, { showArchived = !showArchived }, actions)
            }
        }
    }
}

/** Lo que se abre encima: hoja del día, hoja del hábito y hoja de edición. */
@Composable
private fun MonthOverlays(state: MonthUiState, viewModel: MonthViewModel) {
    state.daySheet?.let { DaySheet(it, onToggle = viewModel::toggleDayHabit, onDismiss = viewModel::closeDay) }
    state.habitSheet?.let {
        HabitSheet(it, onEdit = viewModel::editFromSheet, onArchive = viewModel::archiveFromSheet, onDismiss = viewModel::closeHabitSheet)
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
}
