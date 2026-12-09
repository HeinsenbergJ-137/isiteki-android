package com.isiteki.app.testing

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.OnboardingHabit
import com.isiteki.app.domain.rules.OnboardingInput
import com.isiteki.app.domain.rules.SIZE_MEDIUM_MINUTES
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Calendario de referencia: 2026-11-30 y 2026-12-07 son lunes; 2026-12-06 es domingo.
fun dec(day: Int) = LocalDate(2026, 12, day)
val NOV30 = LocalDate(2026, 11, 30)

val EVERY_DAY: Set<DayOfWeek> = DayOfWeek.entries.toSet()
val WEEKDAYS: Set<DayOfWeek> = setOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
)

fun habit(
    id: String = "h1",
    createdOn: LocalDate = NOV30,
    days: Set<DayOfWeek> = EVERY_DAY,
    archivedOn: LocalDate? = null,
    type: HabitType = HabitType.NON_NEGOTIABLE,
    area: Area = Area.BODY,
    minutes: Int = 30,
    timesPerWeek: Int? = null,
) = HabitWithSchedules(
    habit = Habit(
        id = id,
        title = "Hábito $id",
        area = area,
        type = type,
        minutes = minutes,
        createdOn = createdOn,
        archivedOn = archivedOn,
    ),
    schedules = listOf(
        HabitSchedule(
            habitId = id,
            effectiveFrom = createdOn,
            cadence = timesPerWeek?.let { Cadence.TimesPerWeek(it) } ?: Cadence.Days(days),
        ),
    ),
)

fun logOf(habit: HabitWithSchedules, date: LocalDate) = HabitLog(
    habitId = habit.habit.id,
    localDate = date,
    minutes = habit.habit.minutes,
    areaAtLog = habit.habit.area,
)

fun review(date: LocalDate, sleep: Float? = null, moment: String? = null) =
    MorningReview(reviewedDate = date, sleepHours = sleep, memorableMoment = moment)

/** Días de una versión de días fijos (los tests de programación anteriores a `Cadence`). */
val HabitSchedule.daysOfWeek: Set<DayOfWeek> get() = (cadence as Cadence.Days).days

/** Reprogramar a días fijos. */
fun reschedule(current: List<HabitSchedule>, habitId: String, days: Set<DayOfWeek>, from: LocalDate) =
    com.isiteki.app.domain.rules.reschedule(current, habitId, Cadence.Days(days), from)

/**
 * Onboarding mínimo de los tests: un perfil con un único hábito diario de 30 min (los tests que no
 * prueban el onboarding solo necesitan un perfil y un hábito).
 */
fun onboardingInput(
    name: String = "Neo",
    reviewTime: LocalTime = LocalTime(7, 30),
    habit: String = "Entrenar",
    area: Area = Area.BODY,
    type: HabitType = HabitType.NON_NEGOTIABLE,
    birthDate: LocalDate? = null,
) = OnboardingInput(
    name = name,
    birthDate = birthDate,
    habits = listOf(OnboardingHabit(HabitDraft(habit, area, type, SIZE_MEDIUM_MINUTES, Cadence.Days(EVERY_DAY)))),
    reviewTime = reviewTime,
)
