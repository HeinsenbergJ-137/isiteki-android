package com.isiteki.app.feature.month

import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.rules.DayNoteCheck
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.MonthCell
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

/** Estado de Mes: datos del dominio + estado efímero → lo que se pinta. */
internal fun monthUiState(s: MonthSources, t: MonthTransient): MonthUiState {
    val today = s.journal.today
    val month = t.shown ?: today.yearMonth
    val grid = MonthGridData(s, month)
    val plan = s.monthPlans.firstOrNull { it.month == month }
    val offer = prepareMonthOffer(today, s.monthPlans)
    val editable = isMonthPlanEditable(month, today)
    val (archived, active) = s.journal.habits.sortedWith(habitOrder).partition { isArchivedBy(it, today) }
    // Protagonista (D-039): brilla si existe el día de referencia del mes (hoy, o su último día si ya
    // pasó). En el mes en curso, la fila lo muestra también si llega más adelante en el mes.
    val glowing = leadHabitOn(s.monthPlans, s.journal.habits, monthReferenceDate(month, today))
    val lead = plan?.leadHabitId?.let { id -> s.journal.habits.firstOrNull { it.habit.id == id } }
        ?.takeIf { it.habit.id == glowing || (editable && canLead(it, month, today)) }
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
        reflection = reflectionLine(plan?.reflection),
        lead = lead?.let { LeadChoiceUi(it.habit.id, habitOn(it.habit, monthReferenceDate(month, today)).title) },
        leadEditable = editable,
        leadChoices = if (t.leadPicker &&
            editable
        ) {
            leadChoices(s.journal.habits, month, today).map { LeadChoiceUi(it.habit.id, habitOn(it.habit, today).title) }
        } else {
            emptyList()
        },
        leadPicker = t.leadPicker && editable,
        goals = plan?.goals.orEmpty().sortedBy { it.slot }.map { MonthGoalUi(it.slot, "${it.slot + 1}", it.text, it.done) },
        goalsEditable = editable,
        groups = grid.groups.map { g -> MonthGroupUi(g.type.label(), g.habits.map { columnUi(it, month, today, glowing) }) },
        days = grid.days.mapIndexed { i, d ->
            MonthDayUi(d, "${d.day}", dayLetter(d.dayOfWeek), d == today, d.dayOfWeek == DayOfWeek.SUNDAY, grid.cellsOn(i))
        },
        sleep = grid.days.map { grid.sleep[it] },
        bestOfDay = bestOfDay(grid, s),
        daySheet = t.selectedDay?.let { daySheet(grid, s, it) },
        habitSheet = t.selectedHabit?.let { habitSheet(grid, s, it, t.confirmArchive) },
        habits = active.map { habitUi(it, today) },
        archived = archived.map { habitUi(it, today) },
        reorderFailures = t.reorderFailures,
        editor = t.editor,
        notice = t.notice,
        life = lifeUi(s),
    )
}

private fun columnUi(item: HabitWithSchedules, month: YearMonth, today: LocalDate, lead: String?): MonthColumnUi {
    val weekly = monthColumnCadence(item, month, today) as? Cadence.TimesPerWeek
    return MonthColumnUi(item.habit.id, item.habit.title, weekly?.let { "${it.times}/sem" }, lead = item.habit.id == lead)
}

private fun bestOfDay(grid: MonthGridData, s: MonthSources): List<BestOfDayUi> {
    val notes = s.journal.notes.associate { it.date to it.bestOfDay }
    return grid.days.map { d ->
        BestOfDayUi(
            date = d,
            label = "${d.day} ${dayLetter(d.dayOfWeek)}",
            text = notes[d].orEmpty(),
            editable = checkDayNote(d, grid.today, grid.reviewed) == DayNoteCheck.OK,
        )
    }
}

private fun daySheet(grid: MonthGridData, s: MonthSources, date: LocalDate): DaySheetUi? {
    val index = grid.days.indexOf(date).takeIf { it >= 0 } ?: return null
    val cells = grid.cellsOn(index)
    val tally = dayTally(cells)
    return DaySheetUi(
        date = date,
        title = formatDay(date),
        tally = "${tally.done}/${tally.due}",
        sleep = formatSleep(grid.sleep[date]),
        bestOfDay = s.journal.notes.firstOrNull { it.date == date }?.bestOfDay,
        habits = grid.columns.zip(cells).filter { (_, cell) -> cell != MonthCell.NOT_DUE }.map { (item, cell) ->
            DayHabitUi(
                id = item.habit.id,
                title = habitOn(item.habit, date).title,
                done = cell == MonthCell.DONE,
                markable = checkLog(item, date, grid.today, grid.reviewed) == LogCheck.OK,
            )
        },
    )
}

private fun habitSheet(grid: MonthGridData, s: MonthSources, id: String, confirmArchive: Boolean): HabitSheetUi? {
    val item = s.journal.habits.firstOrNull { it.habit.id == id }?.on(monthReferenceDate(grid.month, grid.today)) ?: return null
    val cells = grid.cells[id]
    val percent = cells?.let { monthPercent(item, grid.month, it, grid.today, grid.reviewed) }
    val totals = monthHabitTotals(id, grid.month, s.journal.logs, grid.today)
    val canEdit = !isArchivedBy(item, grid.today)
    // Semanal todo el mes: las veces en lugar del % (decisión «% de los días fijos», D-031).
    val weekly = isWeeklyAllMonth(item, grid.month)
    return HabitSheetUi(
        id = id,
        title = item.habit.title,
        percentLabel = if (weekly) "SEMANAL" else "% ESTE MES",
        percent = if (weekly) timesThisMonth(totals.times) else percent?.let { "$it %" } ?: "--",
        times = "${totals.times}",
        minutes = formatDuration(totals.minutes),
        canEdit = canEdit,
        confirmArchive = confirmArchive && canEdit,
    )
}

/** `Cuerpo · 45 min · L M X J V · 07:00` y, si algo cambia más adelante, `desde el 1 ENE`. */
private fun habitUi(item: HabitWithSchedules, today: LocalDate): MonthHabitUi {
    val habit = habitOn(item.habit, today)
    val detail = habitDetailText(draftOf(item, today)) + (habit.startTime?.let { " · ${formatTime(it)}" } ?: "")
    val upcoming = upcomingChange(item.habit, today)?.let {
        when (it.kind) {
            UpcomingKind.STARTS, UpcomingKind.CHANGES -> formatPendingFrom(it.from)
            UpcomingKind.ENDS -> "fuera ${formatPendingFrom(it.from)}"
        }
    }
    return MonthHabitUi(habit.id, habit.title, detail, habit.type, upcoming)
}

private fun lifeUi(s: MonthSources): LifeUi {
    val profile = s.journal.profile ?: return LifeUi()
    val life = lifeWeeks(profile.birthDate, s.journal.today, profile.lifeHorizonYears) ?: return LifeUi()
    val line = when {
        s.settings.hardMode -> "Esta semana no vuelve."
        life.left == 1 -> "Te queda 1 semana."
        else -> "Te quedan ${formatThousands(life.left)} semanas."
    }
    return LifeUi(
        hasBirth = true,
        total = life.total,
        lived = life.lived,
        current = (life.current - 1).takeIf { life.currentInGrid },
        summary = "SEMANA ${formatThousands(life.current)} DE ${formatThousands(life.total)} · ${formatTenths(life.percentTenths)} %",
        line = line,
    )
}
