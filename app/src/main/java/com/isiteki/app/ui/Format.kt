package com.isiteki.app.ui

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

// Formato de presentación (mayúsculas, mono). Solo texto: sin reglas de negocio.

private val DayShort = mapOf(
    DayOfWeek.MONDAY to "LUN",
    DayOfWeek.TUESDAY to "MAR",
    DayOfWeek.WEDNESDAY to "MIÉ",
    DayOfWeek.THURSDAY to "JUE",
    DayOfWeek.FRIDAY to "VIE",
    DayOfWeek.SATURDAY to "SÁB",
    DayOfWeek.SUNDAY to "DOM",
)

private val DayLetters = mapOf(
    DayOfWeek.MONDAY to "L",
    DayOfWeek.TUESDAY to "M",
    DayOfWeek.WEDNESDAY to "X",
    DayOfWeek.THURSDAY to "J",
    DayOfWeek.FRIDAY to "V",
    DayOfWeek.SATURDAY to "S",
    DayOfWeek.SUNDAY to "D",
)

private val MonthShort = listOf("ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC")
private val MonthLong = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
)

fun twoDigits(n: Int): String = n.toString().padStart(2, '0')

/** `LUN 07 DIC 2026`. */
fun formatDay(date: LocalDate): String =
    "${DayShort.getValue(date.dayOfWeek)} ${twoDigits(date.day)} ${MonthShort[date.month.ordinal]} ${date.year}"

/** `12/03/2027`. */
fun formatNumericDate(date: LocalDate): String = "${twoDigits(date.day)}/${twoDigits(date.month.number)}/${date.year}"

/** `MAR 08 DIC`. */
fun formatShortDay(date: LocalDate): String =
    "${DayShort.getValue(date.dayOfWeek)} ${twoDigits(date.day)} ${MonthShort[date.month.ordinal]}"

/** `Diciembre 2026`. */
fun formatMonth(year: Int, month: Month): String = "${MonthLong[month.ordinal]} $year"

/** `Enero`. */
fun monthName(month: Month): String = MonthLong[month.ordinal]

/** Letra del día de la semana del cuaderno: `L M X J V S D`. */
fun dayLetter(day: DayOfWeek): String = DayLetters.getValue(day)

private val DayLong = mapOf(
    DayOfWeek.MONDAY to "lunes",
    DayOfWeek.TUESDAY to "martes",
    DayOfWeek.WEDNESDAY to "miércoles",
    DayOfWeek.THURSDAY to "jueves",
    DayOfWeek.FRIDAY to "viernes",
    DayOfWeek.SATURDAY to "sábado",
    DayOfWeek.SUNDAY to "domingo",
)

/** `jueves`. */
fun weekdayName(day: DayOfWeek): String = DayLong.getValue(day)

/** `12 ene 2027`: fecha de un hito en Personaje. */
fun formatLongDate(date: LocalDate): String = "${date.day} ${MonthShort[date.month.ordinal].lowercase()} ${date.year}"

/** `desde el 1 ENE`: cuándo vale un cambio pendiente (D-031). */
fun formatPendingFrom(date: LocalDate): String = "desde el ${date.day} ${MonthShort[date.month.ordinal]}"

/** Décimas como número con coma decimal: `338` → `33,8`. */
fun formatTenths(tenths: Int): String = "${tenths / 10},${tenths % 10}"

fun formatTime(time: LocalTime): String = "${twoDigits(time.hour)}:${twoDigits(time.minute)}"

/**
 * Cuenta atrás del enfoque (D-032): `24:13`, o `1:05:00` desde una hora. Los segundos se redondean
 * hacia arriba: al empezar se ve `45:00` y `00:00` solo cuando el tiempo se cumplió.
 */
fun formatCountdown(millis: Long): String {
    val total = (millis.coerceAtLeast(0) + 999) / 1_000
    val hours = (total / 3_600).toInt()
    val minutes = (total / 60 % 60).toInt()
    val seconds = (total % 60).toInt()
    return if (hours > 0) "$hours:${twoDigits(minutes)}:${twoDigits(seconds)}" else "${twoDigits(minutes)}:${twoDigits(seconds)}"
}

/** Hora local `07:45` de un instante en epoch ms (el final de un enfoque, D-032). */
fun formatClock(epochMillis: Long, zone: TimeZone): String =
    formatTime(Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone).time)

/** `6 h 30`, `7 h` (Mes de un vistazo, D-040), o `—` sin dato. */
fun formatSleepHours(hours: Float?): String {
    if (hours == null) return "—"
    val minutes = Math.round(hours * 60)
    return if (minutes % 60 == 0) "${minutes / 60} h" else "${minutes / 60} h ${twoDigits(minutes % 60)}"
}

/** `7–13 DIC`, `30 NOV–6 DIC` o `28 DIC–3 ENE`: lunes a domingo. */
fun formatWeekRange(monday: LocalDate, sunday: LocalDate): String =
    if (monday.month == sunday.month) {
        "${monday.day}–${sunday.day} ${MonthShort[sunday.month.ordinal]}"
    } else {
        "${monday.day} ${MonthShort[monday.month.ordinal]}–${sunday.day} ${MonthShort[sunday.month.ordinal]}"
    }

/** `10 de diciembre`. */
fun formatDayOfMonth(date: LocalDate): String = "${date.day} de ${MonthLong[date.month.ordinal].lowercase()}"

/** `JUE 10`, la etiqueta corta de una línea de «Lo mejor». */
fun formatDayTag(date: LocalDate): String = "${DayShort.getValue(date.dayOfWeek)} ${date.day}"

/** `7.5 H`, `8 H`, `-- H`. */
fun formatSleep(hours: Float?): String = when {
    hours == null -> "-- H"
    hours % 1f == 0f -> "${hours.toInt()} H"
    else -> "$hours H"
}

fun Area.label(): String = displayName.uppercase()

fun HabitType.label(): String = displayName.uppercase()

/** Estado de un día para la racha, en una palabra. */
fun statusLabel(status: com.isiteki.app.domain.rules.DayStatus): String = when (status) {
    com.isiteki.app.domain.rules.DayStatus.DONE -> "CUMPLIDO"
    com.isiteki.app.domain.rules.DayStatus.PENDING -> "PENDIENTE"
    com.isiteki.app.domain.rules.DayStatus.MISSED -> "FALLADO"
    com.isiteki.app.domain.rules.DayStatus.SHIELDED -> "ESCUDO"
    com.isiteki.app.domain.rules.DayStatus.NEUTRAL -> "LIBRE"
}
