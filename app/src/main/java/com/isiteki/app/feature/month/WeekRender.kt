package com.isiteki.app.feature.month

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.rules.DayHeat
import com.isiteki.app.domain.rules.MonthFacts
import com.isiteki.app.domain.rules.WeekCommitment
import com.isiteki.app.domain.rules.firstWeek
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.leadHabitOn
import com.isiteki.app.domain.rules.sleepAverage
import com.isiteki.app.domain.rules.sleepByWakeDate
import com.isiteki.app.domain.rules.weekDays
import com.isiteki.app.domain.rules.weekNextStep
import com.isiteki.app.domain.rules.weekOverview
import com.isiteki.app.domain.rules.weekQuickSummary
import com.isiteki.app.domain.rules.weekStart
import com.isiteki.app.ui.formatDayOfMonth
import com.isiteki.app.ui.formatDayTag
import com.isiteki.app.ui.formatSleepHours
import com.isiteki.app.ui.formatWeekRange
import kotlinx.datetime.LocalDate

// SEMANA (D-040): resumen, línea del sistema, 7 días, compromisos, horas, sueño y lo mejor.

internal fun weekUi(s: MonthSources, t: MonthTransient, facts: MonthFacts): WeekUi {
    val today = facts.today
    val current = weekStart(today)
    val first = firstWeek(facts)
    val monday = (t.week ?: current).coerceIn(first, current)
    val days = weekDays(monday)
    val week = weekOverview(monday, facts)
    val summary = weekQuickSummary(monday, facts)
    val notes = s.journal.notes.associate { it.date to it.bestOfDay }
    val lead = leadHabitOn(s.monthPlans, s.journal.habits, monday.coerceAtLeast(today).coerceAtMost(days.last()))
    return WeekUi(
        monday = monday,
        title = "SEMANA ${formatWeekRange(monday, days.last())}",
        canGoPrevious = monday > first,
        canGoNext = monday < current,
        summary = listOf(
            SummaryCellUi(summary.percent?.let { "$it %" } ?: "—", "SEMANA"),
            SummaryCellUi(formatDuration(summary.minutes), "HORAS"),
            SummaryCellUi(
                if (summary.streak == 1) "1 día" else "${summary.streak} días",
                // La racha es la de hoy: en una semana pasada se dice, para no leerla como la de entonces.
                "${if (monday < current) "RACHA ACTUAL" else "RACHA"} · ESCUDO ${if (summary.shieldFree) "■" else "□"}",
            ),
        ),
        nextStep = weekNextStep(week),
        progress = week.completion.percent?.let { it / 100f },
        days = week.days.map { heatDayUi(it, today, it.date in notes) },
        todayIndex = days.indexOf(today).takeIf { it >= 0 },
        commitments = week.commitments.map { commitmentUi(it, s, days.last().coerceAtMost(today).coerceAtLeast(monday), lead) },
        hours = hoursUi(week.minutes, week.areaMinutes, closest = null),
        sleep = sleepUi(days, facts, insight = null),
        notes = days.mapNotNull { d -> notes[d]?.let { NoteLineUi(d, formatDayTag(d), it) } },
    )
}

private fun commitmentUi(c: WeekCommitment, s: MonthSources, reference: LocalDate, lead: String?): CommitmentUi {
    val habit = s.journal.habits.first { it.habit.id == c.habitId }.habit
    val counter = "${minOf(c.done, c.target)}/${c.target}" + if (c.partial) " · semana parcial" else ""
    return CommitmentUi(c.habitId, habitOn(habit, reference).title, c.cells, counter, c.missing, c.habitId == lead)
}

/** Casilla del calendario con su descripción: `10 de diciembre, 3 de 5`. */
internal fun heatDayUi(day: DayHeat, today: LocalDate, hasNote: Boolean): HeatDayUi {
    val tally = if (day.due > 0 && day.date <= today) ", ${day.done} de ${day.due}" else ""
    val note = if (hasNote) ", con lo mejor del día" else ""
    return HeatDayUi(
        date = day.date,
        number = "${day.date.day}",
        kind = day.kind,
        fraction = day.fraction,
        isToday = day.date == today,
        hasNote = hasNote,
        description = "${formatDayOfMonth(day.date)}$tally$note" + if (day.date == today) ", hoy" else "",
    )
}

/** `+7 h 15 min` y una barra por área, de más a menos; [closest] en MES. */
internal fun hoursUi(minutes: Long, areas: List<Pair<Area, Long>>, closest: String?): HoursUi {
    val max = areas.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1L
    return HoursUi(
        total = "+${formatDuration(minutes)}",
        bars = areas.map { (area, m) -> AreaBarUi(area.displayName, formatDuration(m), m.toFloat() / max) },
        closest = closest,
    )
}

/** Noches de [days] (regla D+1) y su media: `MEDIA 6 h 45`. */
internal fun sleepUi(days: List<LocalDate>, facts: MonthFacts, insight: String?): SleepUi {
    val sleep = sleepByWakeDate(facts.reviews)
    return SleepUi(
        nights = days.map { if (it <= facts.today) sleep[it] else null },
        average = sleepAverage(days.filter { it <= facts.today }, facts)?.let { "MEDIA ${formatSleepHours(it)}" },
        insight = insight,
    )
}
