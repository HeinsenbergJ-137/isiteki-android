package com.isiteki.app.feature.today

import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.rules.HARD_MODE_HEADER
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.ONE_HABIT_IS_ENOUGH
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.domain.rules.YESTERDAY_CLOSED
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.dayCompletion
import com.isiteki.app.domain.rules.earnedLogs
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.globalProgressText
import com.isiteki.app.domain.rules.habitMinutes
import com.isiteki.app.domain.rules.isDayOpen
import com.isiteki.app.domain.rules.lifeWeekText
import com.isiteki.app.domain.rules.minutesOn
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.reviewAvailability
import com.isiteki.app.domain.rules.scheduledOn
import com.isiteki.app.domain.rules.totalLifeWeeks
import com.isiteki.app.domain.rules.weekOfLife
import com.isiteki.app.domain.rules.weeklyOn
import com.isiteki.app.domain.rules.weeklyProgress
import com.isiteki.app.ui.formatShortDay
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate

/** Estado de la pantalla Hoy a partir del diario [j], los ajustes locales [prefs] y el estado efímero [t]. */
internal fun todayUiState(j: Journal, prefs: LocalSettings, t: Transient): TodayUiState {
    val today = j.today
    val profile = j.profile
    val progress = computeProgress(j.habits, j.logs, j.reviews, today)
    val reviewed = j.reviews.map { it.reviewedDate }.toSet()
    val completion = dayCompletion(j.habits, j.logs, today)
    val yesterday = today.previousDay()
    val yesterdayCompletion = dayCompletion(j.habits, j.logs, yesterday)
    val yesterdayOpen = profile != null && yesterday >= profile.startDate && isDayOpen(yesterday, today, reviewed)
    val lifeWeek = profile?.birthDate?.takeIf { it <= today }?.let {
        lifeWeekText(weekOfLife(it, today), totalLifeWeeks(profile.lifeHorizonYears)).uppercase()
    }
    // Solo registros ya llegados (D-011): con la fecha simulada hacia atrás, las marcas
    // posteriores no adelantan el progreso semanal.
    val earned = earnedLogs(j.logs, today)
    val todayHabits = rowsFor(j.habits, earned, today)
    val yesterdayHabits = rowsFor(j.habits, earned, yesterday)
    val yesterdayCount = if (yesterdayCompletion.scheduled ==
        0
    ) {
        ""
    } else {
        "  ${yesterdayCompletion.done}/${yesterdayCompletion.scheduled}"
    }
    return TodayUiState(
        loading = false,
        date = today,
        header = listOfNotNull(formatShortDay(today), lifeWeek).joinToString(" · "),
        hardModeLine = HARD_MODE_HEADER.takeIf { prefs.hardMode },
        streak = progress.streak.current,
        bestStreak = progress.streak.best,
        shieldAvailable = progress.streak.shieldAvailable,
        nudge = ONE_HABIT_IS_ENOUGH.takeIf { j.logs.none { it.localDate == today } },
        todayCount = "${completion.done}/${completion.scheduled}",
        habits = todayHabits.first,
        weekly = todayHabits.second,
        yesterdayDate = yesterday,
        yesterdayTitle = "AYER · ${formatShortDay(yesterday)}$yesterdayCount",
        yesterdayDot = yesterdayOpen && yesterdayCompletion.done < yesterdayCompletion.scheduled,
        yesterdayHabits = yesterdayHabits.first,
        yesterdayWeekly = yesterdayHabits.second,
        yesterdayEditable = yesterdayOpen,
        yesterdayClosedLine = YESTERDAY_CLOSED.takeIf { yesterday in reviewed },
        reviewAvailable = profile != null &&
            reviewAvailability(yesterday, today, profile.startDate, yesterday in reviewed) == ReviewAvailability.AVAILABLE,
        minutesToday = "HOY +${formatDuration(minutesOn(j.logs, today))}",
        levelText = globalProgressText(progress.global),
        levelProgress = progress.global.progress,
        showEditHint = !prefs.editHintSeen && (todayHabits.first.isNotEmpty() || todayHabits.second.isNotEmpty()),
        streakHelpOpen = t.streakHelpOpen,
        editor = t.editor,
        micro = t.micro,
        fullDay = t.fullDay,
        notice = t.notice,
    )
}

/** Filas de días fijos y de hábitos semanales de [date]. */
private fun rowsFor(
    all: List<HabitWithSchedules>,
    allLogs: List<HabitLog>,
    date: LocalDate,
): Pair<List<HabitRowUi>, List<HabitRowUi>> {
    val logsOfDay = allLogs.filter { it.localDate == date }.associateBy { it.habitId }
    fun row(item: HabitWithSchedules, weekly: String? = null, met: Boolean = false, partial: Boolean = false): HabitRowUi {
        val log = logsOfDay[item.habit.id]
        // Hecha: minutos y área congelados en el registro. Pendiente: los valores actuales.
        val area = log?.areaAtLog ?: item.habit.area
        val minutes = habitMinutes(item.habit.minutes, log).toLong()
        return HabitRowUi(
            id = item.habit.id,
            title = item.habit.title,
            type = item.habit.type,
            subtitle = "${area.displayName} · ${formatDuration(minutes)}",
            done = log != null,
            weekly = weekly,
            weeklyMet = met,
            partialWeek = partial,
        )
    }
    val fixed = scheduledOn(all, date).map { row(it) }
    val weekly = weeklyOn(all, date).map { item ->
        val p = weeklyProgress(item, allLogs, date)!!
        row(item, weekly = p.label, met = p.isMet, partial = p.isPartial)
    }
    return fixed to weekly
}

internal fun noticeFor(reason: LogCheck): String = when (reason) {
    LogCheck.OUT_OF_WINDOW -> "Ese día ya está cerrado."
    LogCheck.DAY_CLOSED_BY_REVIEW -> "Ese día ya lo cerraste en la revisión."
    LogCheck.NOT_SCHEDULED -> "Ese hábito no tocaba ese día."
    LogCheck.FUTURE -> "Ese día aún no ha llegado."
    LogCheck.OK -> ""
}
