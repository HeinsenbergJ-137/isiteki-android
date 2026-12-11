package com.isiteki.app.domain.rules

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth

// Línea del sistema, sueño y comparación con el mes anterior (D-040). Tono neutro siempre (D-036):
// un hecho y el siguiente paso, nunca un juicio. Todas las frases pasan por el test de palabras
// prohibidas de ToneRulesTest.

/**
 * Línea del sistema de MES, solo en el mes en curso: cuánto llevas hoy y qué falta para que la semana
 * cuente (`Hoy llevas 2 de 5. Con 3 hábitos más, esta semana cuenta.`); cambia al completar el día
 * (`Día completo hoy. …`). `null` si no hay nada útil que decir.
 */
fun monthNextStep(month: YearMonth, facts: MonthFacts): String? {
    if (month != facts.today.yearMonth) return null
    val due = scheduledOn(facts.habits, facts.today)
    val doneToday = facts.doneByDate[facts.today].orEmpty()
    val todayLine = when {
        due.isEmpty() -> null
        due.all { it.habit.id in doneToday } -> "Día completo hoy."
        else -> "Hoy llevas ${due.count { it.habit.id in doneToday }} de ${due.size}."
    }
    val week = weekOverview(weekStart(facts.today), facts)
    // Si la semana ya no llega, lo de hoy ya es la siguiente acción: no se repite «Hoy…».
    val unreachable = (week.needed ?: 0) > week.reachable
    val weekLine = weekNextStep(week).takeUnless { unreachable && todayLine != null }
    return listOfNotNull(todayLine, weekLine).joinToString(" ").ifEmpty { null }
}

/**
 * Línea del sistema de SEMANA. La actual: si ya cuenta, su %; si aún puede contar, cuántos
 * cumplimientos faltan para el 70 %; si ya no llega, lo que hoy se puede marcar (nunca una promesa
 * imposible ni un reproche). Una pasada: `Semana contada.` o `Semana no contada.`. `null` sin nada
 * esperado.
 */
fun weekNextStep(week: WeekOverview): String? {
    val needed = week.needed ?: return null
    return when (week.state) {
        WeekState.CURRENT -> when {
            needed == 0 -> "Esta semana cuenta. Vas al ${week.completion.percent} %."
            needed <= week.reachable -> "Con ${plural(needed, "hábito", "hábitos")} más, esta semana cuenta."
            week.openToday > 0 -> "Hoy puedes marcar ${plural(week.openToday, "hábito", "hábitos")}."
            else -> "El lunes empieza otra semana."
        }
        WeekState.COUNTED -> "Semana contada."
        WeekState.NOT_COUNTED, WeekState.UNLOGGED -> "Semana no contada."
        WeekState.BEFORE_APP, WeekState.FUTURE -> null
    }
}

private fun plural(n: Int, one: String, many: String): String = if (n == 1) "1 $one" else "$n $many"

/** Horas de sueño desde las que una noche cuenta como «7 h o más». */
const val SLEEP_GOOD_HOURS = 7f

/** Noches mínimas para decir algo del sueño, mínimas por grupo y diferencia mínima en puntos. */
const val SLEEP_INSIGHT_MIN_NIGHTS = 10
const val SLEEP_INSIGHT_MIN_GROUP = 3
const val SLEEP_INSIGHT_MIN_GAP = 5

/** Cumplimiento de los días tras dormir 7 h o más ([enough]) y tras dormir menos ([less]). */
data class SleepInsight(val enough: Int, val less: Int)

/**
 * Relación del sueño con lo cumplido en [days]. Cada noche cuenta para el día en que terminó (D+1,
 * `sleepByWakeDate`) si ese día está cerrado y tenía días fijos. Con menos de 10 noches, menos de 3 en
 * un grupo o menos de 5 puntos de diferencia, `null`: no se inventan relaciones.
 */
fun sleepInsight(days: Iterable<LocalDate>, facts: MonthFacts): SleepInsight? {
    val sleep = sleepByWakeDate(facts.reviews)
    val nights = days.mapNotNull { date ->
        val hours = sleep[date] ?: return@mapNotNull null
        if (date > facts.today || isDayOpen(date, facts.today, facts.reviewedDates)) return@mapNotNull null
        val tally = fixedTally(listOf(date), facts).takeIf { it.due > 0 } ?: return@mapNotNull null
        (hours >= SLEEP_GOOD_HOURS) to tally
    }
    val (good, bad) = nights.partition { it.first }
    if (nights.size < SLEEP_INSIGHT_MIN_NIGHTS || good.size < SLEEP_INSIGHT_MIN_GROUP || bad.size < SLEEP_INSIGHT_MIN_GROUP) return null
    val percent = { group: List<Pair<Boolean, FixedTally>> ->
        Math.round(group.sumOf { it.second.done } * 100f / group.sumOf { it.second.due })
    }
    val insight = SleepInsight(percent(good), percent(bad))
    return insight.takeIf { kotlin.math.abs(it.enough - it.less) >= SLEEP_INSIGHT_MIN_GAP }
}

/** `Cuando duermes 7 h o más cumples el 82 %. Con menos, el 55 %.` */
fun sleepInsightText(i: SleepInsight): String = "Cuando duermes 7 h o más cumples el ${i.enough} %. Con menos, el ${i.less} %."

/** Media de horas de sueño de [days] (regla D+1), o `null` sin noches. */
fun sleepAverage(days: Iterable<LocalDate>, facts: MonthFacts): Float? {
    val sleep = sleepByWakeDate(facts.reviews)
    return days.mapNotNull { sleep[it] }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
}

/**
 * FRENTE A NOVIEMBRE: % de días fijos de los dos meses y horas comparadas **al mismo día del mes**
 * (el de referencia: hoy, o el último día de un mes pasado).
 */
data class MonthComparison(
    val previous: YearMonth,
    val percent: Int?,
    val previousPercent: Int?,
    val minutes: Long,
    val previousMinutes: Long,
) {
    val points: Int? get() = percent?.let { p -> previousPercent?.let { p - it } }
    val minutesDiff: Long get() = minutes - previousMinutes
}

/** Comparación de [month] con el anterior, o `null` si el anterior no tiene datos. */
fun monthVsPrevious(month: YearMonth, facts: MonthFacts): MonthComparison? {
    val previous = month.minusMonth()
    val previousTally = fixedTally(previous.days, facts)
    val previousAll = minutesIn(previous.firstDay..previous.lastDay, facts)
    if (previousTally.due == 0 && previousAll == 0L) return null
    val reference = monthReferenceDate(month, facts.today)
    val cut = LocalDate(previous.year, previous.month, minOf(reference.day, previous.lastDay.day))
    return MonthComparison(
        previous = previous,
        percent = fixedTally(month.days, facts).percent,
        previousPercent = previousTally.percent,
        minutes = minutesIn(month.firstDay..reference, facts),
        previousMinutes = minutesIn(previous.firstDay..cut, facts),
    )
}

/** `+8 puntos`, `−3 puntos` o `igual`; `null` si falta un %. */
fun pointsText(c: MonthComparison): String? = c.points?.let {
    when {
        it > 0 -> "+${plural(it, "punto", "puntos")}"
        it < 0 -> "−${plural(-it, "punto", "puntos")}"
        else -> "igual"
    }
}

/** `al mismo ritmo`, `+2 h` o `−1 h 30 min`. */
fun minutesDiffText(c: MonthComparison): String = when {
    c.minutesDiff > 0 -> "+${formatDuration(c.minutesDiff)}"
    c.minutesDiff < 0 -> "−${formatDuration(-c.minutesDiff)}"
    else -> "al mismo ritmo"
}
