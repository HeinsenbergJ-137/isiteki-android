package com.isiteki.app.feature.month

import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.LifeMark
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.rules.DayNoteCheck
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.MonthCell
import com.isiteki.app.domain.rules.MonthFacts
import com.isiteki.app.domain.rules.UpcomingKind
import com.isiteki.app.domain.rules.canLead
import com.isiteki.app.domain.rules.checkDayNote
import com.isiteki.app.domain.rules.checkLog
import com.isiteki.app.domain.rules.dayTally
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.formatThousands
import com.isiteki.app.domain.rules.habitDetailText
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.habitOrder
import com.isiteki.app.domain.rules.isArchivedBy
import com.isiteki.app.domain.rules.isMonthPlanEditable
import com.isiteki.app.domain.rules.isWeeklyAllMonth
import com.isiteki.app.domain.rules.leadChoices
import com.isiteki.app.domain.rules.leadHabitOn
import com.isiteki.app.domain.rules.lifeWeeks
import com.isiteki.app.domain.rules.monthCells
import com.isiteki.app.domain.rules.monthColumnCadence
import com.isiteki.app.domain.rules.monthColumnGroups
import com.isiteki.app.domain.rules.monthHabitTotals
import com.isiteki.app.domain.rules.monthPercent
import com.isiteki.app.domain.rules.monthReferenceDate
import com.isiteki.app.domain.rules.on
import com.isiteki.app.domain.rules.prepareMonthOffer
import com.isiteki.app.domain.rules.reflectionLine
import com.isiteki.app.domain.rules.sleepByWakeDate
import com.isiteki.app.domain.rules.timesThisMonth
import com.isiteki.app.domain.rules.upcomingChange
import com.isiteki.app.ui.dayLetter
import com.isiteki.app.ui.formatDay
import com.isiteki.app.ui.formatPendingFrom
import com.isiteki.app.ui.formatSleep
import com.isiteki.app.ui.formatTenths
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.label
import com.isiteki.app.ui.monthName
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth

/** Datos de los que sale la pantalla Mes. */
internal data class MonthSources(
    val journal: Journal,
    val dayPlans: List<DayPlan>,
    val monthPlans: List<MonthPlan>,
    val settings: LocalSettings,
    /** Fechas marcadas en VIDA (D-039). */
    val lifeMarks: List<LifeMark> = emptyList(),
)

/** Cuadrícula del mes ya calculada: columnas en orden de grupos y sus celdas (una por día). */
internal class MonthGridData(sources: MonthSources, val month: YearMonth) {
    val today: LocalDate = sources.journal.today
    val reviewed: Set<LocalDate> = sources.journal.reviews.map { it.reviewedDate }.toSet()
    val groups = monthColumnGroups(sources.journal.habits, month, sources.journal.logs, today)
    val columns: List<HabitWithSchedules> = groups.flatMap { it.habits }
    val days: List<LocalDate> = month.days.toList()
    val cells: Map<String, List<MonthCell>> = columns.associate {
        it.habit.id to monthCells(it, month, today, sources.journal.logs, sources.dayPlans, sources.journal.reviews)
    }
    val sleep: Map<LocalDate, Float> = sleepByWakeDate(sources.journal.reviews)

    fun cellsOn(index: Int): List<MonthCell> = columns.map { cells.getValue(it.habit.id)[index] }
}

/** Hechos del dominio para las vistas nuevas (D-040): el primer día en la app es el del perfil. */
internal fun MonthSources.facts(): MonthFacts = MonthFacts(
    habits = journal.habits,
    logs = journal.logs,
    dayPlans = dayPlans,
    reviews = journal.reviews,
    today = journal.today,
    startDate = journal.profile?.startDate ?: journal.today,
)

/** Estado de Mes: datos del dominio + estado efímero → lo que se pinta. */
internal fun monthUiState(s: MonthSources, t: MonthTransient): MonthUiState {
    val today = s.journal.today
    val month = t.shown ?: today.yearMonth
    val facts = s.facts()
    val grid = MonthGridData(s, month)
    val plan = s.monthPlans.firstOrNull { it.month == month }
    val offer = prepareMonthOffer(today, s.monthPlans)
    val editable = isMonthPlanEditable(month, today)
    val glowing = leadHabitOn(s.monthPlans, s.journal.habits, monthReferenceDate(month, today))
    var number = 0
    return MonthUiState(
        loading = false,
        tab = t.tab,
        month = month,
        title = "${monthName(month.month).uppercase()} ${month.year}",
        canGoNext = month < today.yearMonth,
        prepare = offer,
        prepareLabel = offer?.let { "PREPARA ${monthName(it.month).uppercase()} ›" },
        mantra = plan?.mantra,
        mantraEditable = editable,
        editingMantra = t.editingMantra && editable,
        // En un mes pasado, la reflexión va bajo el calendario (D-039); en el mes en curso aún no existe.
        reflection = reflectionLine(plan?.reflection).takeIf { month < today.yearMonth },
        goals = plan?.goals.orEmpty().sortedBy { it.slot }.map { MonthGoalUi(it.slot, "${it.slot + 1}", it.text, it.done) },
        goalsEditable = editable,
        week = weekUi(s, t, facts),
        overview = overviewUi(s, month, facts, plan),
        habitsGrid = s.settings.habitsGrid,
        cards = habitCards(s, facts),
        activeOrder = s.journal.habits.sortedWith(habitOrder).filterNot { isArchivedBy(it, facts.today) }.map { it.habit.id },
        groups = grid.groups.map { g -> MonthGroupUi(g.type.label(), g.habits.map { columnUi(it, ++number, month, today, glowing) }) },
        days = grid.days.mapIndexed { i, d ->
            MonthDayUi(d, "${d.day}", dayLetter(d.dayOfWeek), d == today, d.dayOfWeek == DayOfWeek.SUNDAY, grid.cellsOn(i))
        },
        daySheet = t.selectedDay?.let { daySheet(s, facts, it) },
        habitSheet = t.selectedHabit?.let { habitSheet(grid, s, it, t.confirmArchive) },
        archived = s.journal.habits.sortedWith(habitOrder).filter { isArchivedBy(it, today) }.map { archivedUi(it, today) },
        reorderFailures = t.reorderFailures,
        editor = t.editor,
        notice = t.notice,
        life = lifeUi(s, t),
    )
}

private fun columnUi(item: HabitWithSchedules, number: Int, month: YearMonth, today: LocalDate, lead: String?): MonthColumnUi {
    val weekly = monthColumnCadence(item, month, today) as? Cadence.TimesPerWeek
    return MonthColumnUi(item.habit.id, number, item.habit.title, weekly?.let { "${it.times}/sem" }, lead = item.habit.id == lead)
}

private fun habitSheet(grid: MonthGridData, s: MonthSources, id: String, confirmArchive: Boolean): HabitSheetUi? {
    val item = s.journal.habits.firstOrNull { it.habit.id == id }?.on(monthReferenceDate(grid.month, grid.today)) ?: return null
    val cells = grid.cells[id] ?: monthCells(item, grid.month, grid.today, s.journal.logs, s.dayPlans, s.journal.reviews)
    val percent = monthPercent(item, grid.month, cells, grid.today, grid.reviewed)
    val totals = monthHabitTotals(id, grid.month, s.journal.logs, grid.today)
    val canEdit = !isArchivedBy(item, grid.today)
    // Semanal todo el mes: las veces en lugar del % (decisión «% de los días fijos», D-031).
    val weekly = isWeeklyAllMonth(item, grid.month)
    // El protagonista que se ve y se cambia es el del mes mostrado; solo el mes en curso se cambia.
    val month = grid.month
    val plan = s.monthPlans.firstOrNull { it.month == month }
    val current = month == grid.today.yearMonth
    return HabitSheetUi(
        id = id,
        title = item.habit.title,
        percentLabel = if (weekly) "SEMANAL" else "% ESTE MES",
        percent = if (weekly) timesThisMonth(totals.times) else percent?.let { "$it %" } ?: "--",
        times = "${totals.times}",
        minutes = formatDuration(totals.minutes),
        canEdit = canEdit,
        confirmArchive = confirmArchive && canEdit,
        lead = plan?.leadHabitId == id,
        alarm = item.habit.alarm,
        canLead = current && (plan?.leadHabitId == id || canLead(item, month, grid.today)),
        month = month,
    )
}

/** Archivado: `Cuerpo · 45 min · L M X J V · 07:00`. */
private fun archivedUi(item: HabitWithSchedules, today: LocalDate): MonthHabitUi {
    val habit = habitOn(item.habit, today)
    val detail = habitDetailText(draftOf(item, today)) + (habit.startTime?.let { " · ${formatTime(it)}" } ?: "")
    return MonthHabitUi(habit.id, habit.title, detail, habit.type, upcoming = null)
}

/** `desde el 1 ENE` (o `fuera desde el 1 ENE`) si algo de [item] cambia más adelante. */
internal fun upcomingText(item: HabitWithSchedules, today: LocalDate): String? = upcomingChange(item.habit, today)?.let {
    when (it.kind) {
        UpcomingKind.STARTS, UpcomingKind.CHANGES -> formatPendingFrom(it.from)
        UpcomingKind.ENDS -> "fuera ${formatPendingFrom(it.from)}"
    }
}
