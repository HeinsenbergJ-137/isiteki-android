package com.isiteki.app.feature.month

import com.isiteki.app.domain.rules.DayNoteCheck
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.MonthCell
import com.isiteki.app.domain.rules.MonthFacts
import com.isiteki.app.domain.rules.checkDayNote
import com.isiteki.app.domain.rules.checkLog
import com.isiteki.app.domain.rules.dayTally
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.habitOrder
import com.isiteki.app.domain.rules.isDueOn
import com.isiteki.app.domain.rules.minutesOn
import com.isiteki.app.domain.rules.monthCell
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.sleepByWakeDate
import com.isiteki.app.domain.rules.weeklyProgress
import com.isiteki.app.ui.formatSleepHours
import com.isiteki.app.ui.weekdayName
import kotlinx.datetime.LocalDate

/**
 * Hoja del día (D-040): todo lo de [date] junto. Los hábitos que tocaban (`habitOn` de ese día),
 * marcables solo con la ventana abierta (`checkLog`, el mismo registro de siempre); el sueño de la
 * noche que terminó ese día (D+1) y «Lo mejor del día». En un día futuro, solo lo que tocará.
 */
internal fun daySheet(s: MonthSources, facts: MonthFacts, date: LocalDate): DaySheetUi {
    val today = facts.today
    val future = date > today
    val done = facts.earned.filter { it.localDate == date }.map { it.habitId }.toSet()
    val skipped = s.dayPlans.filter { it.localDate == date && it.skipped }.map { it.habitId }.toSet()
    val items = facts.habits.sortedWith(habitOrder).filter { isDueOn(it, date) || it.habit.id in done }
    val cells = items.map { item ->
        val id = item.habit.id
        monthCell(item, date, today, dateIf(id in done, date), dateIf(id in skipped, date), facts.reviewedDates)
    }
    val habits = items.mapIndexed { i, item ->
        val id = item.habit.id
        val cell = cells[i]
        DayHabitUi(
            id = id,
            title = habitOn(item.habit, date).title,
            done = cell == MonthCell.DONE,
            markable = !future && checkLog(item, date, today, facts.reviewedDates) == LogCheck.OK,
            weekly = weeklyProgress(item, facts.earned, date)?.let { "semanal · ${minOf(it.done, it.target)}/${it.target}" },
            // Quitado de ese día (D-028): `—`, también en un día futuro ya quitado.
            skipped = id in skipped && cell != MonthCell.DONE,
            future = future,
        )
    }
    // Como la hoja de antes (`dayTally`): cuenta todo lo que tocaba, también un semanal de ese día.
    val tally = dayTally(cells)
    return DaySheetUi(
        date = date,
        title = dayTitle(date, today),
        tally = if (future) null else "${tally.done} DE ${tally.due} · ${formatDuration(minutesOn(facts.earned, date))}",
        sleep = sleepByWakeDate(facts.reviews)[date]?.takeIf { !future }?.let(::formatSleepHours),
        bestOfDay = s.journal.notes.firstOrNull { it.date == date }?.bestOfDay,
        bestOfDayEditable = checkDayNote(date, today, facts.reviewedDates) == DayNoteCheck.OK,
        habits = habits,
    )
}

private fun dateIf(condition: Boolean, date: LocalDate): Set<LocalDate> = if (condition) setOf(date) else emptySet()

/** `JUEVES 10 · AYER`, `VIERNES 11 · HOY` o `LUNES 30 NOV`. */
private fun dayTitle(date: LocalDate, today: LocalDate): String {
    val base = "${weekdayName(date.dayOfWeek).uppercase()} ${date.day}"
    return when (date) {
        today -> "$base · HOY"
        today.previousDay() -> "$base · AYER"
        else -> base
    }
}
