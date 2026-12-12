package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.MorningReview
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth

// Mes de un vistazo (D-040): lecturas puras sobre las reglas de siempre (semana, horas, cuadrícula).
// No cambian ninguna regla: solo resumen lo que ya calculan WeekRules, TimeRules y MonthGridRules.

/**
 * Lo que necesitan las vistas de Mes, visto desde [today]. [startDate] es el primer día en la app:
 * lo anterior se dibuja rayado. Los registros futuros no cuentan hasta su día (D-011, [earned]).
 */
data class MonthFacts(
    val habits: List<HabitWithSchedules>,
    val logs: List<HabitLog>,
    val dayPlans: List<DayPlan>,
    val reviews: List<MorningReview>,
    val today: LocalDate,
    val startDate: LocalDate,
) {
    val reviewedDates: Set<LocalDate> = reviews.map { it.reviewedDate }.toSet()
    val earned: List<HabitLog> = earnedLogs(logs, today)
    internal val doneByDate: Map<LocalDate, Set<String>> = earned.groupBy {
        it.localDate
    }.mapValues { (_, l) -> l.map { it.habitId }.toSet() }
}

/** Cómo se pinta un día en el calendario de calor. */
enum class DayHeatKind {
    /** Todos los fijos del día hechos (o, sin fijos, algo registrado): blanco con brillo. */
    FULL,

    /** Parte de los fijos: relleno gris proporcional. */
    PARTIAL,

    /** Pasado u hoy sin nada de lo fijo: solo el borde. Nunca una X. */
    EMPTY,

    /** Antes del primer día en la app: rayado. */
    BEFORE_APP,

    /** Aún no ha llegado. */
    FUTURE,

    /** Sin compromisos ni registros: como el futuro. */
    NEUTRAL,
}

/** Un día del calendario: [done] de [due] hábitos de días fijos (como `dayCompletion`). */
data class DayHeat(val date: LocalDate, val kind: DayHeatKind, val done: Int, val due: Int) {
    /** Parte rellena de 0 a 1 (solo tiene sentido en [DayHeatKind.PARTIAL]). */
    val fraction: Float get() = if (due == 0) 0f else done.toFloat() / due
}

/** Estado de [date] en el calendario de calor (D-040). Lo quitado de hoy sigue exigido (D-028). */
fun dayHeat(date: LocalDate, facts: MonthFacts): DayHeat {
    val day = dayCompletion(facts.habits, facts.earned, date)
    val logged = facts.doneByDate[date].orEmpty().isNotEmpty()
    val kind = when {
        date > facts.today -> DayHeatKind.FUTURE
        date < facts.startDate -> DayHeatKind.BEFORE_APP
        day.scheduled == 0 -> if (logged) DayHeatKind.FULL else DayHeatKind.NEUTRAL
        day.done == day.scheduled -> DayHeatKind.FULL
        day.done > 0 -> DayHeatKind.PARTIAL
        else -> DayHeatKind.EMPTY
    }
    return DayHeat(date, kind, day.done, day.scheduled)
}

/** Calor de cada día de [month], del 1 al último. */
fun monthHeat(month: YearMonth, facts: MonthFacts): List<DayHeat> = month.days.map { dayHeat(it, facts) }.toList()

/**
 * Hábitos de días fijos cumplidos ([done]) de los que tocaban ([due]). Como `monthPercent`: un día
 * abierto sin marcar aún no cuenta (pendiente); uno cerrado sin marcar, sí (también si se quitó).
 */
data class FixedTally(val done: Int, val due: Int) {
    val percent: Int? get() = if (due == 0) null else Math.round(done * 100f / due)
}

/**
 * [FixedTally] de [days], solo desde el primer día en la app y hasta hoy. Es la suma de lo que cuenta
 * `monthPercent` hábito a hábito (las mismas celdas): así el resumen, la tarjeta y la hoja del hábito
 * nunca se contradicen, tampoco con un registro en un día que dejó de tocar tras editar los días.
 */
fun fixedTally(days: Iterable<LocalDate>, facts: MonthFacts): FixedTally {
    val range = days.filter { it >= facts.startDate && it <= facts.today }
    var tally = FixedTally(0, 0)
    facts.habits.forEach { item -> tally += habitFixedTally(item, range, facts) }
    return tally
}

private operator fun FixedTally.plus(o: FixedTally) = FixedTally(done + o.done, due + o.due)

/**
 * Días fijos de [item] en [days] (ya recortados a la app y a hoy), como `monthPercent`: cuenta lo
 * hecho, lo fallado y lo quitado ya cerrado; un día abierto sin marcar y un día semanal, no.
 */
private fun habitFixedTally(item: HabitWithSchedules, days: List<LocalDate>, facts: MonthFacts): FixedTally {
    val id = item.habit.id
    val done = facts.earned.filter { it.habitId == id }.map { it.localDate }.toSet()
    val skipped = facts.dayPlans.filter { it.habitId == id && it.skipped }.map { it.localDate }.toSet()
    var tally = FixedTally(0, 0)
    days.filter { cadenceOn(item, it) is Cadence.Days }.forEach { date ->
        val cell = monthCell(item, date, facts.today, done, skipped, facts.reviewedDates)
        val closed = !isDayOpen(date, facts.today, facts.reviewedDates)
        if (cell == MonthCell.DONE || cell == MonthCell.MISSED || (cell == MonthCell.SKIPPED && closed)) {
            tally += FixedTally(if (cell == MonthCell.DONE) 1 else 0, 1)
        }
    }
    return tally
}

/** `S1` … `S5`: semana de [month] que empieza en [monday] (las que cruzan van al mes de su lunes). */
data class MonthWeek(val number: Int, val monday: LocalDate, val state: WeekState, val percent: Int?)

/** Semanas cuyo lunes cae en [month], con su estado y su % (semana parcial incluida, D-020). */
fun monthWeeks(month: YearMonth, facts: MonthFacts): List<MonthWeek> =
    month.days.filter { it.dayOfWeek == DayOfWeek.MONDAY }.toList().mapIndexed { i, monday ->
        MonthWeek(
            number = i + 1,
            monday = monday,
            state = weekState(facts.habits, facts.earned, monday, facts.today, facts.startDate),
            percent = weekCompletion(facts.habits, facts.earned, monday).percent,
        )
    }

/** Minutos ganados en [days] (D-011). */
fun minutesIn(days: ClosedRange<LocalDate>, facts: MonthFacts): Long = totalMinutes(facts.earned.filter { it.localDate in days })

/** Minutos de cada área en [days], de más a menos, con las cuatro áreas (0 si no hay nada). */
fun areaMinutesIn(days: ClosedRange<LocalDate>, facts: MonthFacts): List<Pair<Area, Long>> {
    val byArea = minutesByArea(facts.earned.filter { it.localDate in days })
    return Area.entries.map { it to (byArea[it] ?: 0L) }.sortedByDescending { it.second }
}

/** Horas de este mes por área (HORAS DE ESTE MES), de más a menos. */
fun monthAreaMinutes(month: YearMonth, facts: MonthFacts): List<Pair<Area, Long>> = areaMinutesIn(month.firstDay..month.lastDay, facts)

/** Área que menos tiempo necesita para subir: `Profesión: faltan 3 h para NV 4 · D`. */
data class ClosestLevelUp(val area: Area, val nextLevel: Int, val nextRank: AreaRank, val minutesLeft: Long)

/** Entre las áreas con horas y sin DOMINIO, la más cercana a su siguiente nivel; `null` si ninguna. */
fun closestLevelUp(facts: MonthFacts): ClosestLevelUp? =
    areaLevels(facts.logs, facts.today).filterValues { it.totalMinutes > 0 && !it.isMastery }.entries
        .minWithOrNull(compareBy({ it.value.minutesToNext }, { it.key.ordinal }))
        ?.let { (area, info) ->
            ClosestLevelUp(area, info.level + 1, areaRank(info.level + 1, info.nextLevelMinutes), info.minutesToNext)
        }

/** `Profesión: faltan 3 h para NV 4 · D` (lo que falta, hacia arriba). */
fun closestLevelUpText(c: ClosestLevelUp): String =
    "${c.area.displayName}: faltan ${formatHoursLeft(c.minutesLeft)} para NV ${c.nextLevel} · ${c.nextRank.label}"

/** Las tres cifras de SEMANA: % de la semana, minutos, racha y si el escudo de esa semana sigue libre. */
data class WeekQuickSummary(val percent: Int?, val minutes: Long, val streak: Int, val shieldFree: Boolean)

/** Las tres cifras de MES: % de días fijos, minutos y objetivos logrados de los escritos. */
data class MonthQuickSummary(val percent: Int?, val minutes: Long, val goalsDone: Int, val goalsTotal: Int)

/** Resumen de la semana de [monday]. La racha y el escudo salen de `computeStreak` (D-004). */
fun weekQuickSummary(monday: LocalDate, facts: MonthFacts): WeekQuickSummary {
    val streak = computeProgress(facts.habits, facts.logs, facts.reviews, facts.today).streak
    val days = weekDays(monday)
    return WeekQuickSummary(
        percent = weekCompletion(facts.habits, facts.earned, monday).percent,
        minutes = minutesIn(days.first()..days.last(), facts),
        streak = streak.current,
        shieldFree = days.none { streak.statuses[it] == DayStatus.SHIELDED },
    )
}

/** Resumen de [month]: los objetivos sin escribir no cuentan (`—` si no hay ninguno). */
fun monthQuickSummary(month: YearMonth, facts: MonthFacts, plan: MonthPlan?): MonthQuickSummary = MonthQuickSummary(
    percent = fixedTally(month.days, facts).percent,
    minutes = minutesIn(month.firstDay..month.lastDay, facts),
    goalsDone = plan?.goals.orEmpty().count { it.done },
    goalsTotal = plan?.goals.orEmpty().size,
)

/** Casilla de la tira del mes de una tarjeta de hábito. */
enum class StripCell { DONE, OPEN, NOT_DUE, BEFORE_APP, FUTURE }

/**
 * Tarjeta de un hábito en HÁBITOS: [done] de [due] días fijos de este mes (como `monthPercent`), o,
 * si hoy es semanal, su [weekly] de la semana (D-020); minutos del mes y una casilla por día.
 */
data class HabitMonthCard(
    val habitId: String,
    val done: Int,
    val due: Int,
    val weekly: WeeklyProgress?,
    val minutes: Long,
    val strip: List<StripCell>,
    val lead: Boolean,
)

/** Tarjeta de [item] en [month]; [leadId] es el protagonista del día de referencia (`leadHabitOn`). */
fun habitMonthCard(item: HabitWithSchedules, month: YearMonth, facts: MonthFacts, leadId: String?): HabitMonthCard {
    val days = month.days.toList()
    val cells = monthCells(item, month, facts.today, facts.earned, facts.dayPlans, facts.reviews)
    // Lo anterior al primer día en la app no se exige: se dibuja rayado. El recuento es el del resumen.
    val tally = habitFixedTally(item, days.filter { it >= facts.startDate && it <= facts.today }, facts)
    val reference = monthReferenceDate(month, facts.today)
    return HabitMonthCard(
        habitId = item.habit.id,
        done = tally.done,
        due = tally.due,
        weekly = weeklyProgress(item, facts.earned, reference),
        minutes = monthHabitTotals(item.habit.id, month, facts.logs, facts.today).minutes,
        strip = days.mapIndexed { i, date ->
            when {
                date < facts.startDate -> StripCell.BEFORE_APP
                cells[i] == MonthCell.DONE -> StripCell.DONE
                cells[i] == MonthCell.NOT_DUE -> StripCell.NOT_DUE
                cells[i] == MonthCell.FUTURE -> StripCell.FUTURE
                else -> StripCell.OPEN
            }
        },
        lead = item.habit.id == leadId,
    )
}

/** Si [month] es anterior al mes del primer día en la app (no hay nada que enseñar). */
fun isBeforeApp(month: YearMonth, facts: MonthFacts): Boolean = month < facts.startDate.yearMonth
