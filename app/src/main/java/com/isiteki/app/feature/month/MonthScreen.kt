package com.isiteki.app.feature.month

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.ui.components.HabitEditorSheet
import com.isiteki.app.ui.components.ScreenHeader
import com.isiteki.app.ui.components.SystemNotice
import com.isiteki.app.ui.components.SystemNoticeUi
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** Eventos de la pantalla Mes, para que las partes no reciban el ViewModel. */
internal class MonthActions(
    val onTab: (MonthTab) -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onPreviousWeek: () -> Unit,
    val onNextWeek: () -> Unit,
    val onPrepare: (YearMonth) -> Unit,
    val onMantra: (YearMonth, String) -> Unit,
    val onEditMantra: () -> Unit,
    val onGoal: (Int) -> Unit,
    val onOpenDay: (LocalDate) -> Unit,
    val onOpenHabitSheet: (String) -> Unit,
    val onNewHabit: () -> Unit,
    val onReorderGroup: (List<String>) -> Unit,
    val onHabitsGrid: (Boolean) -> Unit,
    val onSetBirthDate: () -> Unit,
    val life: LifeMarkActions,
)

/** Id del aviso que deja otra pantalla al volver: uno a la vez, se consume al mostrarse. */
private const val RESULT_NOTICE_ID = -1L

/** Filas de la cuadrícula que quedan por encima de hoy al abrirla (para ver los días anteriores). */
private const val GRID_ROWS_ABOVE_TODAY = 3

/**
 * Mes de un vistazo (D-040): SEMANA (se abre aquí), MES, HÁBITOS y VIDA. [onPrepare] abre «Prepara el
 * mes» y [onSetBirthDate] la fecha de nacimiento en Ajustes. Con [focusHabits] (desde Hoy y Ajustes)
 * abre HÁBITOS una vez. [resultNotice] es el aviso que deja «Prepara el mes» al volver.
 */
@Composable
fun MonthScreen(
    onPrepare: (YearMonth) -> Unit,
    onSetBirthDate: () -> Unit,
    focusHabits: Boolean,
    resultNotice: String?,
    onResultNoticeShown: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MonthViewModel = viewModel(factory = MonthFeature.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = MonthActions(
        onTab = viewModel::selectTab,
        onPrevious = viewModel::previousMonth,
        onNext = viewModel::nextMonth,
        onPreviousWeek = viewModel::previousWeek,
        onNextWeek = viewModel::nextWeek,
        onPrepare = onPrepare,
        onMantra = viewModel::saveMantra,
        onEditMantra = viewModel::editMantra,
        onGoal = viewModel::toggleGoal,
        onOpenDay = viewModel.day::open,
        onOpenHabitSheet = viewModel::openHabitSheet,
        onNewHabit = viewModel::openNewHabit,
        onReorderGroup = viewModel::reorderGroup,
        onHabitsGrid = viewModel::setHabitsGrid,
        onSetBirthDate = onSetBirthDate,
        life = viewModel.marks.let { m ->
            LifeMarkActions(
                onSelectWeek = m::selectWeek,
                onNew = m::openNew,
                onOpen = m::open,
                onLabel = m::setLabel,
                onPickDate = m::pickDate,
                onDate = m::setDate,
                onSave = m::save,
                onDelete = m::delete,
                onClose = m::close,
                onSelectCurrent = m::selectCurrentWeek,
            )
        },
    )
    // Llegar desde Hoy o Ajustes para editar hábitos abre HÁBITOS una sola vez.
    var focusHandled by rememberSaveable { mutableStateOf(!focusHabits) }
    LaunchedEffect(state.loading) {
        if (state.loading || focusHandled) return@LaunchedEffect
        focusHandled = true
        viewModel.selectTab(MonthTab.HABITS)
    }
    Box(modifier.fillMaxSize().background(IsitekiColors.Black)) {
        MonthContent(state, actions)
        SystemNotice(state.notice, onShown = viewModel::onNoticeShown, modifier = Modifier.align(Alignment.TopCenter))
        SystemNotice(
            resultNotice?.let { SystemNoticeUi(RESULT_NOTICE_ID, it) },
            onShown = { onResultNoticeShown() },
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
    MonthOverlays(state, viewModel)
}

@Composable
private fun MonthContent(state: MonthUiState, actions: MonthActions) {
    var showArchived by remember { mutableStateOf(false) }
    var allNotes by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "Mes")
        MonthTabs(state.tab, actions.onTab)
        if (state.loading) return@Column
        val padding = PaddingValues(bottom = Spacing.xxl)
        when (state.tab) {
            MonthTab.WEEK -> LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) { weekContent(state.week, actions) }
            MonthTab.MONTH -> LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                monthContent(state, allNotes, { allNotes = !allNotes }, actions)
            }
            MonthTab.HABITS -> {
                val list = rememberLazyListState()
                val gridScroll = rememberScrollState()
                GridOpensAtToday(state, list)
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = padding) {
                    habitsContent(state, gridScroll, showArchived, { showArchived = !showArchived }, actions)
                }
            }
            MonthTab.LIFE -> LifeView(state.life, actions.onSetBirthDate, actions.life)
        }
    }
}

/**
 * HÁBITOS > CUADRÍCULA abre desplazada hasta hoy, con unos días anteriores a la vista (D-040): lleva
 * la cabecera fija arriba del todo y baja las filas hasta hoy, así que los números de las columnas
 * siempre se ven al abrir.
 */
@Composable
private fun GridOpensAtToday(state: MonthUiState, list: LazyListState) {
    val density = LocalDensity.current
    LaunchedEffect(state.habitsGrid, state.month) {
        if (!state.habitsGrid) return@LaunchedEffect
        val today = state.todayIndex ?: return@LaunchedEffect
        val header = gridHeaderIndex(state)
        snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > header }
        list.scrollToItem(header)
        val rows = (today - GRID_ROWS_ABOVE_TODAY).coerceAtLeast(0)
        if (rows > 0) list.scrollBy(with(density) { (CellHeight * rows).toPx() })
    }
}

/** Posición de la cabecera fija en la lista de HÁBITOS: selector, `PREPARA` si toca, mes y leyenda. */
private fun gridHeaderIndex(state: MonthUiState): Int = 3 + if (state.prepare != null && state.prepareLabel != null) 1 else 0

/** Lo que se abre encima: hoja del día, hoja del hábito y hoja de edición. */
@Composable
private fun MonthOverlays(state: MonthUiState, viewModel: MonthViewModel) {
    state.daySheet?.let { sheet ->
        DaySheet(
            sheet,
            onToggle = viewModel.day::toggle,
            onBestOfDay = { viewModel.day.saveBestOfDay(sheet.date, it) },
            onDismiss = viewModel.day::close,
        )
    }
    state.habitSheet?.let {
        HabitSheet(
            it,
            onEdit = viewModel::editFromSheet,
            onLead = viewModel::toggleLeadFromSheet,
            onAlarm = viewModel::setAlarmFromSheet,
            onArchive = viewModel::archiveFromSheet,
            onDismiss = viewModel::closeHabitSheet,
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
}
