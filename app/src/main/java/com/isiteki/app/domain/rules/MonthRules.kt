package com.isiteki.app.domain.rules

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.plus

// Calendario del mes. La cuadrícula de Mes vive en MonthGridRules.kt (D-031, sustituye a D-008).

/** Días del mes [month] de [year], del 1 al último. */
fun daysOfMonth(year: Int, month: Month): List<LocalDate> {
    val first = LocalDate(year, month, 1)
    val next = first.plus(1, DateTimeUnit.MONTH)
    return generateSequence(first) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it < next }.toList()
}
