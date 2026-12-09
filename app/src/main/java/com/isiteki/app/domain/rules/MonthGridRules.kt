package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

// Cuadrícula de Mes al estilo del método (D-031, sustituye a la de D-008): días en filas, hábitos en
// columnas agrupadas por tipo. Funciones puras.

/** Estado de una celda hábito × día (especificación de la Fase 6 §2.1.5). */
enum class MonthCell {
    /** Registrado ese día: relleno blanco. */
    DONE,

    /** No tocaba: días fijos fuera de su día, antes del alta o desde el archivo. Rayado gris. */
    NOT_DUE,

    /** Quitado de ese día (D-028): `—`. */
    SKIPPED,

    /** Día cerrado, tocaba y no se hizo: vacío, sin X (el hueco honesto del método). */
    MISSED,

    /** Día abierto (hoy o ayer sin revisión) y toca: vacío con borde. */
    PENDING,

    /** Aún no ha llegado. */
    FUTURE,

    /**
     * Semanal en un día cerrado sin registro: vacío, pero **nunca fallado** (un semanal vale
     * cualquier día disponible de su semana).
     */
    AVAILABLE,
}

/**
 * Estado de [item] en [date] visto desde [today]. Orden de las reglas: un registro real manda
 * (`DONE`); después, si no tocaba (`NOT_DUE`, también en el futuro, como el gris del cuaderno); el
 * futuro; el quitado de ese día; abierto (`PENDING`); y, cerrado, `AVAILABLE` si es semanal o
 * `MISSED` si era de días fijos.
 *
 * @param doneDates días con registro de [item].
 * @param skippedDates días en que [item] está quitado (`DayPlan.skipped`, D-028).
 * @param reviewedDates días cerrados por una revisión confirmada (D-003, D-022).
 */
fun monthCell(
    item: HabitWithSchedules,
    date: LocalDate,
    today: LocalDate,
    doneDates: Set<LocalDate>,
    skippedDates: Set<LocalDate>,
    reviewedDates: Set<LocalDate>,
): MonthCell = when {
    date <= today && date in doneDates -> MonthCell.DONE
    !isDueOn(item, date) -> MonthCell.NOT_DUE
    date > today -> MonthCell.FUTURE
    date in skippedDates -> MonthCell.SKIPPED
    isDayOpen(date, today, reviewedDates) -> MonthCell.PENDING
    isWeeklyOn(item, date) -> MonthCell.AVAILABLE
    else -> MonthCell.MISSED
}

/** Celdas de [item] en [month], del día 1 al último, a partir de todos los registros, planes y revisiones. */
fun monthCells(
    item: HabitWithSchedules,
    month: YearMonth,
    today: LocalDate,
    logs: Collection<HabitLog>,
    plans: Collection<DayPlan>,
    reviews: Collection<MorningReview>,
): List<MonthCell> {
    val id = item.habit.id
    val done = logs.filter { it.habitId == id }.map { it.localDate }.toSet()
    val skipped = plans.filter { it.habitId == id && it.skipped }.map { it.localDate }.toSet()
    val reviewed = reviews.map { it.reviewedDate }.toSet()
    return month.days.map { monthCell(item, it, today, done, skipped, reviewed) }
}

/**
 * Si [item] sale en [month]: dado de alta antes de fin de mes y sin archivar antes de que empiece.
 * Uno archivado el mismo día de su alta no existió nunca y no sale.
 */
fun isInMonth(item: HabitWithSchedules, month: YearMonth): Boolean {
    val h = item.habit
    return h.createdOn <= month.lastDay && (h.archivedOn == null || h.archivedOn > maxOf(month.firstDay, h.createdOn))
}

/**
 * Día con el que se rotula [month] visto desde [today] (nombre, tipo y valores de las columnas, D-031):
 * hoy si cae en el mes; si no, el último día de un mes pasado o el primero de uno futuro.
 */
fun monthReferenceDate(month: YearMonth, today: LocalDate): LocalDate = today.coerceIn(month.firstDay, month.lastDay)

/** Orden de los grupos de columnas: `CUMPLIR SIEMPRE`, `ME GUSTARÍA`, `EVITAR`. */
val MONTH_GROUP_ORDER: List<HabitType> = listOf(HabitType.NON_NEGOTIABLE, HabitType.ASPIRATIONAL, HabitType.AVOID)

/** Grupo de columnas de un tipo, con sus hábitos en el orden del usuario. */
data class MonthColumnGroup(val type: HabitType, val habits: List<HabitWithSchedules>)

/**
 * Columnas de [month]: los hábitos que salen en el mes ([isInMonth]) agrupados por tipo en
 * [MONTH_GROUP_ORDER] y, dentro de cada grupo, en el orden del usuario ([habitOrder]). Los grupos
 * vacíos no salen. Cada hábito va con sus valores de [monthReferenceDate] (`on`, D-031): un cambio
 * preparado para el día 1 ya rotula el mes que empieza ese día, y no el anterior.
 */
fun monthColumnGroups(habits: Collection<HabitWithSchedules>, month: YearMonth, today: LocalDate): List<MonthColumnGroup> {
    val reference = monthReferenceDate(month, today)
    val shown = habits.filter { isInMonth(it, month) }.map { it.on(reference) }
    return MONTH_GROUP_ORDER.mapNotNull { type ->
        shown.filter { it.habit.type == type }.sortedWith(habitOrder).takeIf { it.isNotEmpty() }?.let { MonthColumnGroup(type, it) }
    }
}

/**
 * `% este mes` de [item] (hoja del hábito) a partir de sus [cells] de [month]: cumplidos / (cumplidos
 * + días cerrados que tocaban), con los quitados cerrados como no cumplidos (quitar no libra, D-028).
 * Los pendientes y futuros no cuentan. `null` sin días cerrados que tocaran, o si el hábito fue
 * semanal algún día del mes (un semanal nunca falla un día concreto).
 */
fun monthPercent(
    item: HabitWithSchedules,
    month: YearMonth,
    cells: List<MonthCell>,
    today: LocalDate,
    reviewedDates: Set<LocalDate>,
): Int? {
    val days = month.days.toList()
    require(cells.size == days.size) { "Una celda por día del mes" }
    if (days.any { isWeeklyOn(item, it) }) return null
    val closed = { i: Int -> days[i] <= today && !isDayOpen(days[i], today, reviewedDates) }
    val due = cells.indices.count { i ->
        cells[i] == MonthCell.DONE || cells[i] == MonthCell.MISSED || (cells[i] == MonthCell.SKIPPED && closed(i))
    }
    return if (due == 0) null else Math.round(cells.count { it == MonthCell.DONE } * 100f / due)
}

/** Por qué no se puede escribir «lo mejor del día» de un día. */
enum class DayNoteCheck {
    OK,

    /** Ayer, pero su revisión ya se confirmó: queda cerrado (D-022). */
    CLOSED,

    /** Ni hoy ni ayer: solo lectura. */
    OUT_OF_WINDOW,
}

/**
 * Si se puede escribir «lo mejor del día» de [date] desde Mes en [today]: hoy, o ayer mientras siga
 * abierto (D-016, D-022). La revisión de la mañana lo escribe al confirmar, por su propia ruta.
 */
fun checkDayNote(date: LocalDate, today: LocalDate, reviewedDates: Set<LocalDate>): DayNoteCheck = when {
    !isWithinEditWindow(date, today) -> DayNoteCheck.OUT_OF_WINDOW
    !isDayOpen(date, today, reviewedDates) -> DayNoteCheck.CLOSED
    else -> DayNoteCheck.OK
}
