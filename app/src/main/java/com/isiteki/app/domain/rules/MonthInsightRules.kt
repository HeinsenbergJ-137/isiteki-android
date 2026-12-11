package com.isiteki.app.domain.rules

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth

// Línea del sistema, sueño y comparación con el mes anterior (D-040). Tono neutro siempre (D-036):
// un hecho y el siguiente paso, nunca un juicio. Todas las frases pasan por el test de palabras
// prohibidas de ToneRulesTest.

/**
 * Línea del sistema de MES, solo en el mes en curso ([previousName]: `noviembre`). Por encima del
 * mes anterior, cuántos puntos; igual, los días que cuentan; por debajo, solo lo que queda. Sin mes
 * anterior, lo cumplido. `null` si no hay nada útil que decir.
 */
fun monthNextStep(month: YearMonth, facts: MonthFacts, previousName: String): String? {
    if (month != facts.today.yearMonth) return null
    val now = fixedTally(month.days, facts)
    val previous = fixedTally(month.minusMonth().days, facts).percent
    val counted = month.days.count { it <= facts.today && facts.doneByDate[it].orEmpty().isNotEmpty() }
    val diff = now.percent?.let { p -> previous?.let { p - it } }
    // Sin hábitos ni registros no hay nada útil que decir.
    if (now.due == 0 && counted == 0 && scheduledOn(facts.habits, facts.today).isEmpty()) return null
    return when {
        diff != null && diff > 0 -> "Vas ${plural(diff, "punto", "puntos")} por encima de $previousName."
        diff != null && diff < 0 -> remainingLine(facts)
        diff != null && counted > 0 -> "Llevas ${plural(counted, "día que cuenta", "días que cuentan")} este mes."
        previous == null && now.due > 0 -> "${now.done} de ${now.due} días fijos cumplidos."
        counted > 0 -> "Llevas ${plural(counted, "día que cuenta", "días que cuentan")} este mes."
        else -> remainingLine(facts)
    }
}

/** `Quedan 20 días. Hoy tocan 5 hábitos.` (o `Día completo hoy.`); `null` si no queda nada. */
private fun remainingLine(facts: MonthFacts): String? {
    val today = facts.today
    val left = today.daysUntil(today.yearMonth.lastDay)
    val due = scheduledOn(facts.habits, today)
    val doneToday = facts.doneByDate[today].orEmpty()
    val parts = listOfNotNull(
        when (left) {
            0 -> null
            1 -> "Queda 1 día."
            else -> "Quedan $left días."
        },
        when {
            due.isEmpty() -> null
            due.all { it.habit.id in doneToday } -> "Día completo hoy."
            due.size == 1 -> "Hoy toca 1 hábito."
            else -> "Hoy tocan ${due.size} hábitos."
        },
    )
    return parts.joinToString(" ").ifEmpty { null }
}

/**
 * Línea del sistema de SEMANA. La actual: si ya cuenta, su %; si no, cuántos cumplimientos faltan
 * para el 70 %. Una pasada: solo `Semana contada.` o `Semana no contada.`. `null` sin nada esperado.
 */
fun weekNextStep(week: WeekOverview): String? {
    val needed = week.needed ?: return null
    return when (week.state) {
        WeekState.CURRENT -> if (needed == 0) {
            "Esta semana cuenta. Vas al ${week.completion.percent} %."
        } else {
            "Con ${plural(needed, "hábito", "hábitos")} más, esta semana cuenta."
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
