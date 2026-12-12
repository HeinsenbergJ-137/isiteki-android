package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.LifeMark
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// Fechas marcadas en VIDA (idea 15, D-039). Funciones puras. Solo se ven en Mes > VIDA: sin avisos,
// sin horas y sin tocar racha, semana ni hitos. Valen fechas pasadas y futuras.

/** Máximo de grafemas de la etiqueta de una fecha marcada. */
const val LIFE_MARK_LABEL_MAX = 30

/** Máximo de fechas marcadas por perfil. */
const val LIFE_MARKS_MAX = 100

enum class LifeMarkError {
    /** Sin fecha de nacimiento no hay VIDA donde marcar. */
    NO_BIRTH,

    /** La fecha cae fuera del horizonte de vida ([lifeHorizonEnd]). */
    OUT_OF_HORIZON,

    /** Etiqueta vacía (o solo espacios). */
    EMPTY_LABEL,

    /** Etiqueta de más de [LIFE_MARK_LABEL_MAX] grafemas. */
    LABEL_TOO_LONG,

    /** Ya hay [LIFE_MARKS_MAX] fechas marcadas. */
    TOO_MANY,
}

/**
 * Último día del horizonte de [birthDate] con [horizonYears] años: nacimiento + [horizonYears] años,
 * pero nunca después del último día de la cuadrícula de VIDA (52 semanas por año, `LifeClock.kt`):
 * una fecha marcada siempre tiene su semana dibujada.
 */
fun lifeHorizonEnd(birthDate: LocalDate, horizonYears: Int): LocalDate {
    val gridEnd = weekStart(birthDate).plus(totalLifeWeeks(horizonYears) * 7, DateTimeUnit.DAY).minus(1, DateTimeUnit.DAY)
    return minOf(birthDate.plus(horizonYears, DateTimeUnit.YEAR), gridEnd)
}

/** Lo que admite el campo de la etiqueta mientras se escribe: 1 línea y como mucho [LIFE_MARK_LABEL_MAX]. */
fun lifeMarkLabelInput(raw: String): String = takeGraphemes(raw.replace(Regex("[\\r\\n]"), " "), LIFE_MARK_LABEL_MAX)

/**
 * Errores de una fecha marcada en [date] con [label]; vacío si se puede guardar. [otherMarks] son
 * las marcas vivas del perfil sin contar la que se edita: una nueva no cabe si ya hay [LIFE_MARKS_MAX].
 */
fun validateLifeMark(
    date: LocalDate,
    label: String,
    birthDate: LocalDate?,
    horizonYears: Int,
    otherMarks: Int,
): Set<LifeMarkError> = buildSet {
    if (birthDate == null) {
        add(LifeMarkError.NO_BIRTH)
    } else if (date < birthDate || date > lifeHorizonEnd(birthDate, horizonYears)) {
        add(LifeMarkError.OUT_OF_HORIZON)
    }
    val line = normalizeLine(label)
    if (line == null) add(LifeMarkError.EMPTY_LABEL)
    if (line != null && takeGraphemes(line, LIFE_MARK_LABEL_MAX).length < line.length) add(LifeMarkError.LABEL_TOO_LONG)
    if (otherMarks >= LIFE_MARKS_MAX) add(LifeMarkError.TOO_MANY)
}

/** Índice (0) de la semana de [date] en la cuadrícula de VIDA: [weekOfLife] − 1. */
fun lifeMarkWeekIndex(birthDate: LocalDate, date: LocalDate): Int = weekOfLife(birthDate, date) - 1

/**
 * Marcas de [marks] por índice de semana de la cuadrícula ([lifeMarkWeekIndex]), cada semana con sus
 * marcas por fecha. Las que caen fuera del horizonte no se dibujan.
 */
fun lifeMarksByWeek(marks: Collection<LifeMark>, birthDate: LocalDate, horizonYears: Int): Map<Int, List<LifeMark>> {
    val end = lifeHorizonEnd(birthDate, horizonYears)
    return marks.filter { it.date in birthDate..end }
        .sortedWith(compareBy({ it.date }, { it.label }))
        .groupBy { lifeMarkWeekIndex(birthDate, it.date) }
}

/** Primer día de la semana [index] (0) de la cuadrícula de VIDA, nunca antes del nacimiento. */
fun lifeWeekFirstDay(birthDate: LocalDate, index: Int): LocalDate =
    maxOf(birthDate, weekStart(birthDate).plus(index * 7, DateTimeUnit.DAY))
