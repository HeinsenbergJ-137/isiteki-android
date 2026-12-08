package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import kotlinx.datetime.LocalDate

/** Todo el progreso del personaje visto desde [today]. */
data class ProgressSnapshot(
    val today: LocalDate,
    val totalXp: Int,
    val global: LevelInfo,
    val areas: Map<Area, LevelInfo>,
    val streak: StreakInfo,
    private val habits: List<HabitWithSchedules>,
    private val reviewedDates: Set<LocalDate>,
) {
    /**
     * Estado de [date] para la racha. Distingue pendiente (abierto, sin registros) de fallado
     * (cerrado, programado, sin registros). Antes del primer registro no hay racha que salvar,
     * así que un día cerrado y fallado es [DayStatus.MISSED].
     */
    fun statusOf(date: LocalDate): DayStatus = streak.statuses[date] ?: when {
        date > today -> DayStatus.PENDING // el futuro nunca está fallado
        !anyScheduled(habits, date) -> DayStatus.NEUTRAL
        isDayOpen(date, today, reviewedDates) -> DayStatus.PENDING
        else -> DayStatus.MISSED
    }
}

/**
 * Combina hábitos, registros y revisiones en nivel global, niveles por área y racha. Los registros
 * con fecha posterior a [today] no cuentan hasta su día (D-011, ver [earnedLogs]).
 */
fun computeProgress(
    habits: List<HabitWithSchedules>,
    logs: List<HabitLog>,
    reviews: List<MorningReview>,
    today: LocalDate,
): ProgressSnapshot {
    val reviewedDates = reviews.map { it.reviewedDate }.toSet()
    val earned = earnedLogs(logs, today)
    val total = totalXp(earned)
    return ProgressSnapshot(
        today = today,
        totalXp = total,
        global = levelFromXp(total),
        areas = areaLevels(logs, today),
        streak = computeStreak(
            completionDates = earned.map { it.localDate },
            today = today,
            isScheduledDay = { anyScheduled(habits, it) },
            isOpenDay = { isDayOpen(it, today, reviewedDates) },
        ),
        habits = habits,
        reviewedDates = reviewedDates,
    )
}
