package com.isiteki.app.domain.rules

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

// Reloj de vida en semanas (D-015). Horizonte de referencia, no una predicción.

const val LIFE_HORIZON_MIN = 50
const val LIFE_HORIZON_MAX = 100

/** Semanas de un horizonte de [years] años: 52 por año (80 años = 4.160). */
fun totalLifeWeeks(years: Int): Int {
    require(years in LIFE_HORIZON_MIN..LIFE_HORIZON_MAX) { "Horizonte fuera de rango: $years" }
    return years * 52
}

/**
 * Semana de vida en la que cae [today]. La semana 1 es la semana (lunes a domingo) que contiene el
 * nacimiento; el número sube cada lunes: lunes entre la semana de nacimiento y la de hoy, más 1.
 */
fun weekOfLife(birthDate: LocalDate, today: LocalDate): Int {
    require(today >= birthDate) { "Hoy no puede ser anterior al nacimiento" }
    return weekStart(birthDate).daysUntil(weekStart(today)) / 7 + 1
}

/** % del año de [today] ya gastado: día del año / días del año, redondeado hacia abajo. */
fun yearSpentPercent(today: LocalDate): Int {
    val first = LocalDate(today.year, 1, 1)
    val daysInYear = first.daysUntil(first.plus(1, DateTimeUnit.YEAR))
    return today.dayOfYear * 100 / daysInYear
}

/** Número con punto de miles: `1.534`, `4.160`, `12`. */
fun formatThousands(n: Int): String {
    val digits = kotlin.math.abs(n).toString().reversed().chunked(3).joinToString(".").reversed()
    return if (n < 0) "-$digits" else digits
}

/** `Semana 1.534 de 4.160`. */
fun lifeWeekText(week: Int, total: Int): String = "Semana ${formatThousands(week)} de ${formatThousands(total)}"
