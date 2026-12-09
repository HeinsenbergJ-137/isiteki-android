package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth

// Hojas y columnas de Mes, y la vista VIDA (D-031). Funciones puras: `today` siempre es parámetro.

/** `3/4` de la hoja del día: [done] cumplidos de [due] hábitos que tocaban ese día. */
data class DayTally(val done: Int, val due: Int)

/**
 * Cuenta de un día a partir de sus celdas (una por columna): toca todo lo que no es `NOT_DUE`
 * (también un semanal, que vale cualquier día de su semana) y cuenta como hecho lo `DONE`.
 */
fun dayTally(cells: Collection<MonthCell>): DayTally =
    DayTally(done = cells.count { it == MonthCell.DONE }, due = cells.count { it != MonthCell.NOT_DUE })

/** Veces y minutos de un hábito en un mes (hoja del hábito). */
data class MonthHabitTotals(val times: Int, val minutes: Long)

/**
 * Veces y minutos de [habitId] en [month] hasta [today]: cada registro con sus minutos congelados
 * (D-015). Un registro con fecha futura no cuenta hasta su día (D-011).
 */
fun monthHabitTotals(habitId: String, month: YearMonth, logs: Collection<HabitLog>, today: LocalDate): MonthHabitTotals {
    val inMonth = earnedLogs(logs, today).filter { it.habitId == habitId && it.localDate.yearMonth == month }
    return MonthHabitTotals(inMonth.size, totalMinutes(inMonth))
}

/**
 * Cadencia con la que se rotula la columna de [item] en [month] (`2/sem` bajo el nombre): la del
 * último día del mes en que estuvo activo hasta [today] o, si aún no ha llegado ninguno, la del
 * primero. `null` si no estuvo activo ningún día del mes.
 */
fun monthColumnCadence(item: HabitWithSchedules, month: YearMonth, today: LocalDate): Cadence? {
    val active = month.days.filter { isActiveOn(item, it) }
    val reference = active.lastOrNull { it <= today } ?: active.firstOrNull() ?: return null
    return cadenceOn(item, reference)
}

/** `6 veces este mes` (`1 vez este mes`): la hoja de un hábito semanal todo el mes, en lugar del %. */
fun timesThisMonth(times: Int): String = if (times == 1) "1 vez este mes" else "$times veces este mes"

/** Qué cambia en un hábito y aún no vale (D-031). */
enum class UpcomingKind {
    /** Alta futura (hábito nuevo del mes que viene). */
    STARTS,

    /** Cambio pendiente de nombre, área, tipo, minutos u hora ([Habit.pending]). */
    CHANGES,

    /** Archivo futuro (`FUERA` del mes que viene). */
    ENDS,
}

/** Cambio de un hábito que vale desde [from], un día posterior a hoy. */
data class UpcomingChange(val kind: UpcomingKind, val from: LocalDate)

/**
 * Lo próximo que cambia en [habit] visto desde [today] («Hábitos del mes»: `desde el 1 ENE`), o
 * `null` si nada. Si hay varios, manda el archivo, después el alta y después el cambio pendiente.
 */
fun upcomingChange(habit: Habit, today: LocalDate): UpcomingChange? {
    val pending = habit.pending
    return when {
        habit.archivedOn != null && habit.archivedOn > today -> UpcomingChange(UpcomingKind.ENDS, habit.archivedOn)
        habit.createdOn > today -> UpcomingChange(UpcomingKind.STARTS, habit.createdOn)
        pending != null && pending.from > today -> UpcomingChange(UpcomingKind.CHANGES, pending.from)
        else -> null
    }
}

/**
 * Semana de vida de [today] ([current], 1 = la del nacimiento) sobre un horizonte de [total]
 * semanas (52 por año, `LifeClock.kt`). [current] puede pasar de [total] si se vive más que el
 * horizonte: entonces toda la cuadrícula está vivida.
 */
data class LifeWeeks(val current: Int, val total: Int) {
    /** Semanas ya vividas antes de la actual, como mucho [total]. */
    val lived: Int get() = minOf(current - 1, total)

    /** Semanas que quedan después de la actual; nunca negativas. */
    val left: Int get() = maxOf(total - current, 0)

    /** % del horizonte en décimas, hacia abajo: semana 1.407 de 4.160 = 338 (33,8 %). Tope 1000. */
    val percentTenths: Int get() = (minOf(current, total) * 1000L / total).toInt()

    /** Si la semana actual cae dentro de la cuadrícula del horizonte. */
    val currentInGrid: Boolean get() = current <= total
}

/** Vida en semanas para VIDA, o `null` sin fecha de nacimiento (o con una posterior a hoy). */
fun lifeWeeks(birthDate: LocalDate?, today: LocalDate, horizonYears: Int): LifeWeeks? {
    val birth = birthDate?.takeIf { it <= today } ?: return null
    return LifeWeeks(weekOfLife(birth, today), totalLifeWeeks(horizonYears))
}
