package com.isiteki.app.feature.today

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.YESTERDAY_CLOSED
import com.isiteki.app.domain.rules.agendaOrder
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.dayCompletion
import com.isiteki.app.domain.rules.daySetting
import com.isiteki.app.domain.rules.dueOn
import com.isiteki.app.domain.rules.earnedLogs
import com.isiteki.app.domain.rules.effectiveMinutes
import com.isiteki.app.domain.rules.effectiveTime
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.isDayOpen
import com.isiteki.app.domain.rules.isMinutesChanged
import com.isiteki.app.domain.rules.isSerene
import com.isiteki.app.domain.rules.isSkipped
import com.isiteki.app.domain.rules.isTimeChanged
import com.isiteki.app.domain.rules.leadHabitOn
import com.isiteki.app.domain.rules.minutesOn
import com.isiteki.app.domain.rules.needsPlan
import com.isiteki.app.domain.rules.nextDay
import com.isiteki.app.domain.rules.offersPlanTomorrow
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.scheduledOn
import com.isiteki.app.domain.rules.sereneStartHabit
import com.isiteki.app.domain.rules.showsLowMoodCard
import com.isiteki.app.domain.rules.weeklyOn
import com.isiteki.app.domain.rules.weeklyProgress
import com.isiteki.app.domain.rules.withAlarmLabel
import com.isiteki.app.ui.formatShortDay
import com.isiteki.app.ui.formatTime
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Lo que Hoy lee: diario, ajustes locales, planes del día y hora local. */
internal class TodaySources(
    val j: Journal,
    val prefs: LocalSettings,
    val plans: List<DayPlan>,
    val now: LocalTime,
    val focus: FocusSnapshot = FocusSnapshot(),
    /** Planes del mes: el protagonista de cada día (D-039). */
    val monthPlans: List<MonthPlan> = emptyList(),
)

/** Estado de la pantalla Hoy a partir de [src] y del estado efímero [t]. */
internal fun todayUiState(src: TodaySources, t: Transient): TodayUiState {
    val j = src.j
    val today = j.today
    val profile = j.profile
    val progress = computeProgress(j.habits, j.logs, j.reviews, today)
    val reviewed = j.reviews.map { it.reviewedDate }.toSet()
    val completion = dayCompletion(j.habits, j.logs, today)
    val yesterday = today.previousDay()
    val yesterdayCompletion = dayCompletion(j.habits, j.logs, yesterday)
    val yesterdayOpen = profile != null && yesterday >= profile.startDate && isDayOpen(yesterday, today, reviewed)
    // Solo registros ya llegados (D-011): con la fecha simulada hacia atrás, las marcas
    // posteriores no adelantan el progreso semanal.
    val earned = earnedLogs(j.logs, today)
    val serene = isSerene(j.reviews, today)
    val start = if (serene) sereneStartHabit(j.habits, earned, src.plans, today)?.habit?.id else null
    val todayRows = dayRows(
        j.habits,
        earned,
        today,
        src.plans,
        isToday = true,
        leadHabitOn(src.monthPlans, j.habits, today),
    ).startingWith(start)
    val yesterdayRows = dayRows(j.habits, earned, yesterday, emptyList(), isToday = false, leadHabitOn(src.monthPlans, j.habits, yesterday))
    val yesterdayCount = if (yesterdayCompletion.scheduled == 0) "" else "  ${yesterdayCompletion.done}/${yesterdayCompletion.scheduled}"
    return TodayUiState(
        loading = false,
        date = today,
        header = formatShortDay(today),
        serene = serene,
        lowMoodCard = profile != null && showsLowMoodCard(j.reviews, today, profile.id, src.prefs.lowMoodDismissed),
        streak = progress.streak.current,
        bestStreak = progress.streak.best,
        shieldAvailable = progress.streak.shieldAvailable,
        todayCount = "${completion.done}/${completion.scheduled}",
        habits = todayRows.fixed,
        weekly = todayRows.weekly,
        timeColumn = (todayRows.fixed + todayRows.weekly).any { it.time != null },
        skipped = todayRows.skipped,
        skippedOpen = t.skippedOpen && todayRows.skipped.isNotEmpty(),
        planToday = profile != null && needsPlan(today, dueOn(j.habits, today), src.prefs.plannedDates),
        planTomorrow = profile != null &&
            offersPlanTomorrow(src.now, src.prefs.eveningTime, today.nextDay(), j.habits, src.prefs.plannedDates),
        tomorrowDate = today.nextDay(),
        solo = t.soloHabitId?.let { soloUi(it, j, src.plans, src.focus) },
        yesterdayDate = yesterday,
        yesterdayTitle = "AYER · ${formatShortDay(yesterday)}$yesterdayCount",
        yesterdayDot = yesterdayOpen && yesterdayCompletion.done < yesterdayCompletion.scheduled,
        yesterdayHabits = yesterdayRows.fixed,
        yesterdayWeekly = yesterdayRows.weekly,
        yesterdayEditable = yesterdayOpen,
        yesterdayClosedLine = YESTERDAY_CLOSED.takeIf { yesterday in reviewed },
        reviewAvailable = profile != null &&
            reviewAvailability(yesterday, today, profile.startDate, yesterday in reviewed) == ReviewAvailability.AVAILABLE,
        minutesToday = "HOY +${formatDuration(minutesOn(j.logs, today))}",
        levelProgress = progress.global.progress,
        streakHelpOpen = t.streakHelpOpen,
        editor = t.editor,
        micro = t.micro,
        dayCounts = t.dayCounts,
        fullDay = t.fullDay,
        celebrationNotice = t.celebrationNotice,
        notice = t.notice,
        focusStrip = focusStripUi(src.focus, j),
        openFocus = t.openFocus,
    )
}

/** Hoja «Solo hoy» de [habitId], o `null` si hoy ya no toca (archivado, cambio de día). */
private fun soloUi(habitId: String, j: Journal, plans: List<DayPlan>, focus: FocusSnapshot): SoloTodayUi? {
    val item = dueOn(j.habits, j.today).firstOrNull { it.habit.id == habitId } ?: return null
    val plan = plans.firstOrNull { it.habitId == habitId && it.localDate == j.today }
    val done = j.logs.any { it.habitId == habitId && it.localDate == j.today }
    return SoloTodayUi(
        habitId = habitId,
        title = "Solo hoy · ${item.habit.title}",
        done = done,
        setting = daySetting(item.habit, plan),
        focus = soloFocusUi(item, plan, done, focus, j),
    )
}

/** Filas de un día: días fijos, semanales y (solo hoy) quitados. */
private class DayRows(val fixed: List<HabitRowUi>, val weekly: List<HabitRowUi>, val skipped: List<HabitRowUi>)

/**
 * Filas de [date]. Con [isToday] (pestaña HOY, D-028): orden de agenda, hora a la izquierda, minutos
 * del día y quitados aparte. La pestaña AYER no cambia (D-022): orden del usuario y sin hora.
 */
private fun dayRows(
    all: List<HabitWithSchedules>,
    allLogs: List<HabitLog>,
    date: LocalDate,
    plans: List<DayPlan>,
    isToday: Boolean,
    /** Protagonista de [date] (`leadHabitOn`, D-039). */
    lead: String?,
): DayRows {
    val logsOfDay = allLogs.filter { it.localDate == date }.associateBy { it.habitId }
    val plansOfDay = plans.filter { it.localDate == date }.associateBy { it.habitId }
    fun row(item: HabitWithSchedules): HabitRowUi {
        val log = logsOfDay[item.habit.id]
        val plan = plansOfDay[item.habit.id]
        // Hecha: minutos y área congelados en el registro. Pendiente: los del día.
        val area = log?.areaAtLog ?: item.habit.area
        val minutes = (log?.minutes ?: effectiveMinutes(item.habit, plan)).toLong()
        val todayOnly = if (isToday && isMinutesChanged(item.habit, plan)) " hoy" else ""
        val weekly = weeklyProgress(item, allLogs, date)
        return HabitRowUi(
            id = item.habit.id,
            title = item.habit.title,
            type = item.habit.type,
            subtitle = "${area.displayName} · ${formatDuration(minutes)}$todayOnly",
            done = log != null,
            weekly = weekly?.label,
            weeklyMet = weekly?.isMet == true,
            partialWeek = weekly?.isPartial == true,
            time = withAlarmLabel(effectiveTime(item.habit, plan)?.takeIf { isToday }?.let(::formatTime), item.habit.alarm),
            timeChanged = isToday && isTimeChanged(item.habit, plan),
            lead = item.habit.id == lead,
        )
    }
    val order = { items: List<HabitWithSchedules> -> if (isToday) agendaOrder(items, plans, date) else items }
    val fixed = order(scheduledOn(all, date))
    val weekly = order(weeklyOn(all, date))
    val shown = { item: HabitWithSchedules -> !isSkipped(plansOfDay[item.habit.id]) }
    return DayRows(
        fixed = fixed.filter(shown).map(::row),
        weekly = weekly.filter(shown).map(::row),
        skipped = (fixed + weekly).filterNot(shown).map(::row),
    )
}

/**
 * Modo sereno (D-037): el hábito [startId] (el pendiente más corto, [sereneStartHabit]) va el primero de
 * HOY con `▸ empieza aquí`, aunque sea semanal. Sin él, las filas no cambian.
 */
private fun DayRows.startingWith(startId: String?): DayRows {
    val start = (fixed + weekly).firstOrNull { it.id == startId } ?: return this
    return DayRows(
        fixed = listOf(start.copy(startHere = true)) + fixed.filter { it.id != startId },
        weekly = weekly.filter { it.id != startId },
        skipped = skipped,
    )
}

internal fun noticeFor(reason: LogCheck): String = when (reason) {
    LogCheck.OUT_OF_WINDOW -> "Ese día ya está cerrado."
    LogCheck.DAY_CLOSED_BY_REVIEW -> "Ese día ya lo cerraste en la revisión."
    LogCheck.NOT_SCHEDULED -> "Ese hábito no tocaba ese día."
    LogCheck.FUTURE -> "Ese día aún no ha llegado."
    LogCheck.OK -> ""
}
