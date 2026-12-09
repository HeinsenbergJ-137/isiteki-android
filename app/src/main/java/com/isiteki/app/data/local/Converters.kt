package com.isiteki.app.data.local

import androidx.room.TypeConverter
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber

/** Conversores de Room. Fechas y horas en ISO-8601; días de la semana como "1,3,5" (lunes = 1). */
class Converters {
    @TypeConverter
    fun localDateToString(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun stringToLocalDate(value: String?): LocalDate? = value?.let { LocalDate.parse(it) }

    @TypeConverter
    fun localTimeToString(value: LocalTime?): String? = value?.toString()

    @TypeConverter
    fun stringToLocalTime(value: String?): LocalTime? = value?.let { LocalTime.parse(it) }

    /** Mes como `YYYY-MM` (v7, `month_plans`). */
    @TypeConverter
    fun yearMonthToString(value: YearMonth?): String? = value?.toString()

    @TypeConverter
    fun stringToYearMonth(value: String?): YearMonth? = value?.let { YearMonth.parse(it) }

    @TypeConverter
    fun daysToString(value: Set<DayOfWeek>): String =
        value.map { it.isoDayNumber }.sorted().joinToString(",")

    @TypeConverter
    fun stringToDays(value: String): Set<DayOfWeek> =
        if (value.isBlank()) emptySet() else value.split(",").map { DayOfWeek(it.trim().toInt()) }.toSet()
}
