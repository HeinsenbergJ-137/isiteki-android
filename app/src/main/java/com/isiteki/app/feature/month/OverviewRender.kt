package com.isiteki.app.feature.month

import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.rules.MONTH_GROUP_ORDER
import com.isiteki.app.domain.rules.MonthFacts
import com.isiteki.app.domain.rules.closestLevelUp
import com.isiteki.app.domain.rules.closestLevelUpText
import com.isiteki.app.domain.rules.draftOf
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.habitDetailText
import com.isiteki.app.domain.rules.habitMonthCard
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.habitOrder
import com.isiteki.app.domain.rules.isArchivedBy
import com.isiteki.app.domain.rules.leadHabitOn
import com.isiteki.app.domain.rules.minutesDiffText
import com.isiteki.app.domain.rules.monthAreaMinutes
import com.isiteki.app.domain.rules.monthHeat
import com.isiteki.app.domain.rules.monthNextStep
import com.isiteki.app.domain.rules.monthQuickSummary
import com.isiteki.app.domain.rules.monthReferenceDate
import com.isiteki.app.domain.rules.monthVsPrevious
import com.isiteki.app.domain.rules.monthWeeks
import com.isiteki.app.domain.rules.pointsText
import com.isiteki.app.domain.rules.sleepInsight
import com.isiteki.app.domain.rules.sleepInsightText
import com.isiteki.app.ui.formatDayTag
import com.isiteki.app.ui.label
import com.isiteki.app.ui.monthName
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth

// MES y HÁBITOS (D-040): resumen, línea del sistema, calendario, semanas, horas, sueño, lo mejor,
// la comparación con el mes anterior y las tarjetas.

/** Las 3 notas más recientes salen en MES; el resto, con `VER TODAS ›`. */
private const val RECENT_NOTES = 3

internal fun overviewUi(s: MonthSources, month: YearMonth, facts: MonthFacts, plan: MonthPlan?): MonthOverviewUi {
    val days = month.days.toList()
    val summary = monthQuickSummary(month, facts, plan)
    val notes = s.journal.notes.filter { it.date.yearMonth == month && it.date <= facts.today }.sortedByDescending { it.date }
    val noteDates = notes.map { it.date }.toSet()
    val previousName = monthName(month.minusMonth().month).lowercase()
    val insight = sleepInsight(days, facts)
    return MonthOverviewUi(
        summary = listOf(
            SummaryCellUi(summary.percent?.let { "$it %" } ?: "—", "DÍAS FIJOS"),
            SummaryCellUi(formatDuration(summary.minutes), "HORAS"),
            SummaryCellUi(if (summary.goalsTotal == 0) "—" else "${summary.goalsDone} de ${summary.goalsTotal}", "OBJETIVOS"),
        ),
        nextStep = monthNextStep(month, facts),
        leadingBlanks = month.firstDay.dayOfWeek.isoDayNumber - 1,
        heat = monthHeat(month, facts).map { heatDayUi(it, facts.today, it.date in noteDates) },
        weeks = monthWeeks(month, facts).map { WeekStripUi("S${it.number}", it.state, it.percent) },
        hours = hoursUi(summary.minutes, monthAreaMinutes(month, facts), closestLevelUp(facts)?.let(::closestLevelUpText)),
        sleep = sleepUi(days, facts, insight?.let(::sleepInsightText)),
        notes = notes.take(RECENT_NOTES).map { NoteLineUi(it.date, formatDayTag(it.date), it.bestOfDay) },
        allNotes = notes.map { NoteLineUi(it.date, formatDayTag(it.date), it.bestOfDay) },
        comparison = monthVsPrevious(month, facts)?.let { c ->
            ComparisonUi(
                title = "FRENTE A ${monthName(c.previous.month).uppercase()}",
                percent = "DÍAS FIJOS ${c.percent?.let { "$it %" } ?: "—"}" + (pointsText(c)?.let { " · $it" } ?: ""),
                hours = "HORAS ${formatDuration(c.minutes)} · ${minutesDiffText(c)}",
            )
        },
    )
}

/**
 * HÁBITOS > TARJETAS: los hábitos activos hoy (el único sitio donde se editan, D-031), agrupados por
 * tipo con su contador y con las cifras **del mes en curso**, aunque la cuadrícula muestre otro: una
 * tarjeta es el hábito tal como es hoy, y su línea dice «este mes». El protagonista es el de hoy.
 */
internal fun habitCards(s: MonthSources, facts: MonthFacts): List<HabitCardGroupUi> {
    val today = facts.today
    val month = today.yearMonth
    val lead = leadHabitOn(s.monthPlans, s.journal.habits, today)
    val active = s.journal.habits.sortedWith(habitOrder).filterNot { isArchivedBy(it, today) }
    return MONTH_GROUP_ORDER.mapNotNull { type ->
        val cards = active.filter { habitOn(it.habit, today).type == type }.map { cardUi(it, month, facts, lead) }
        cards.takeIf { it.isNotEmpty() }?.let { HabitCardGroupUi("${type.label()} · ${it.size}", it) }
    }
}

private fun cardUi(item: HabitWithSchedules, month: YearMonth, facts: MonthFacts, lead: String?): HabitCardUi {
    val today = facts.today
    val card = habitMonthCard(item, month, facts, lead)
    val counter = card.weekly?.let { "${minOf(it.done, it.target)} de ${it.target} · semana" } ?: "${card.done} de ${card.due}"
    val detail = habitDetailText(draftOf(item, today)) + " · ${formatDuration(card.minutes)} este mes"
    return HabitCardUi(
        id = item.habit.id,
        title = habitOn(item.habit, today).title,
        counter = counter,
        detail = detail,
        strip = card.strip,
        todayIndex = if (month == today.yearMonth) today.day - 1 else null,
        lead = card.lead,
        upcoming = upcomingText(item, today),
    )
}
