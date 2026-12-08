package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitType
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// Reglas de XP, niveles y racha. Funciones puras: sin Android ni reloj del sistema.

/**
 * XP que otorga cumplir (o evitar) un hábito según su tipo (D-005).
 * La revisión matutina no da XP: solo el progreso real suma.
 */
fun xpFor(type: HabitType): Int = when (type) {
    HabitType.NON_NEGOTIABLE -> 20
    HabitType.ASPIRATIONAL -> 15
    HabitType.AVOID -> 15
}

/** XP necesaria para pasar del nivel [level] al siguiente: `100 * level`. */
fun xpToAdvance(level: Int): Int {
    require(level >= 1) { "El nivel mínimo es 1" }
    return 100 * level
}

/**
 * Nivel alcanzado con [totalXp].
 *
 * @property level nivel actual (empieza en 1).
 * @property xpIntoLevel XP acumulada dentro del nivel actual.
 * @property xpForNext XP total que cuesta el nivel actual para pasar al siguiente.
 */
data class LevelInfo(
    val level: Int,
    val xpIntoLevel: Int,
    val xpForNext: Int,
) {
    /** Progreso hacia el siguiente nivel, de 0 a 1. */
    val progress: Float get() = xpIntoLevel.toFloat() / xpForNext
}

fun levelFromXp(totalXp: Int): LevelInfo {
    require(totalXp >= 0) { "La XP no puede ser negativa" }
    var level = 1
    var remaining = totalXp
    while (remaining >= xpToAdvance(level)) {
        remaining -= xpToAdvance(level)
        level++
    }
    return LevelInfo(level = level, xpIntoLevel = remaining, xpForNext = xpToAdvance(level))
}

/**
 * XP que se muestra para un hábito en un día: la congelada en su registro ([HabitLog.xpAwarded]) si
 * ya está hecho, o la que daría hoy por su tipo ([xpFor]) si aún no. Así cambiar los valores de XP
 * nunca reescribe lo ya ganado (D-005).
 *
 * @param log registro activo del hábito ese día, o `null` si no está hecho.
 */
fun habitXp(type: HabitType, log: HabitLog?): Int = log?.xpAwarded ?: xpFor(type)

/**
 * XP ganada en [date]: suma de la XP congelada de los registros de ese día. No mira el reloj:
 * para la XP ya ganada, quien llama pasa un día ya llegado (D-011).
 */
fun xpOn(logs: Collection<HabitLog>, date: LocalDate): Int = totalXp(logs.filter { it.localDate == date })

/**
 * Registros que ya dan XP vistos desde [today]: los de fecha posterior (reloj que retrocede o
 * cambio de zona horaria) no cuentan hasta que llegue su día (D-011), igual que en la racha y la
 * cuadrícula del mes.
 */
fun earnedLogs(logs: Collection<HabitLog>, today: LocalDate): List<HabitLog> = logs.filter { it.localDate <= today }

/** XP total de los registros. Para la XP ganada hasta hoy, filtrar antes con [earnedLogs]. */
fun totalXp(logs: Collection<HabitLog>): Int = logs.sumOf { it.xpAwarded }

/** Nivel global visto desde [today]: la XP ya ganada (D-011, ver [earnedLogs]). */
fun globalLevel(logs: Collection<HabitLog>, today: LocalDate): LevelInfo = levelFromXp(totalXp(earnedLogs(logs, today)))

/**
 * Nivel por área (atributo) visto desde [today], con la misma fórmula que el global y solo con la
 * XP ya ganada (D-011, ver [earnedLogs]). Usa el área congelada en cada registro
 * ([HabitLog.areaAtLog]). Devuelve todas las áreas, también las que no tienen XP.
 */
fun areaLevels(logs: Collection<HabitLog>, today: LocalDate): Map<Area, LevelInfo> {
    val xpByArea = earnedLogs(logs, today).groupBy { it.areaAtLog }.mapValues { (_, l) -> totalXp(l) }
    return Area.entries.associateWith { levelFromXp(xpByArea[it] ?: 0) }
}

/** Estado de un día para la racha. */
enum class DayStatus {
    /** Al menos 1 hábito registrado. Cuenta aunque el día siga abierto. */
    DONE,

    /** Día abierto (hoy, o ayer sin revisión confirmada), programado y sin registros: ni suma ni rompe. */
    PENDING,

    /** Día cerrado, con hábitos programados y sin registros, sin escudo: rompe la racha. */
    MISSED,

    /** Día cerrado y fallado que salvó el escudo de su propia semana: ni suma ni rompe. */
    SHIELDED,

    /** Día sin hábitos programados (abierto o cerrado) y sin registros: neutro. */
    NEUTRAL,
}

/**
 * @property current racha actual en días cumplidos.
 * @property best mejor racha histórica.
 * @property shieldUsedThisWeek si el escudo de la semana de `today` ya se gastó.
 * @property statuses estado de cada día desde el primer día con registros hasta `today`.
 */
data class StreakInfo(
    val current: Int,
    val best: Int,
    val shieldUsedThisWeek: Boolean,
    val statuses: Map<LocalDate, DayStatus> = emptyMap(),
) {
    /** Si el escudo de la semana de `today` sigue libre (1 por semana, D-004). */
    val shieldAvailable: Boolean get() = !shieldUsedThisWeek
}

/**
 * Calcula la racha (D-004).
 *
 * - Un día cuenta si tiene **al menos 1 registro**. Los días abiertos cuentan en cuanto
 *   tienen un registro y se recalculan si se desmarca el último.
 * - Un día sin hábitos programados ([isScheduledDay] = false) y sin registros es neutro.
 * - Un día abierto ([isOpenDay]) y programado sin registros es **pendiente**: ni suma ni rompe
 *   ni gasta escudo.
 * - Un día cerrado, programado y sin registros es un fallo. Si hay racha activa y el escudo
 *   de **la semana del día fallado** (lunes a domingo) está libre, lo gasta y la racha sigue
 *   (ese día no suma). Un domingo fallado que se cierra el lunes gasta el escudo de la semana
 *   anterior, nunca el de la nueva.
 *
 * @param completionDates fechas con al menos un registro (se admiten duplicados).
 * @param isOpenDay si el día sigue abierto. Es obligatorio: ayer sigue abierto hasta que se
 *   confirma su revisión, y solo quien conoce las revisiones puede decirlo (ver [isDayOpen]).
 */
fun computeStreak(
    completionDates: Collection<LocalDate>,
    today: LocalDate,
    isOpenDay: (LocalDate) -> Boolean,
    isScheduledDay: (LocalDate) -> Boolean = { true },
): StreakInfo {
    val done = completionDates.filter { it <= today }.toSet()
    val first = done.minOrNull()
        ?: return StreakInfo(current = 0, best = 0, shieldUsedThisWeek = false)

    var current = 0
    var best = 0
    val weeksWithShieldUsed = mutableSetOf<LocalDate>()
    val statuses = linkedMapOf<LocalDate, DayStatus>()

    var day = first
    while (day <= today) {
        val status = when {
            day in done -> DayStatus.DONE
            !isScheduledDay(day) -> DayStatus.NEUTRAL
            isOpenDay(day) -> DayStatus.PENDING
            current > 0 && weekStart(day) !in weeksWithShieldUsed -> {
                weeksWithShieldUsed += weekStart(day)
                DayStatus.SHIELDED
            }
            else -> DayStatus.MISSED
        }
        when (status) {
            DayStatus.DONE -> {
                current++
                best = maxOf(best, current)
            }
            DayStatus.MISSED -> current = 0
            DayStatus.PENDING, DayStatus.SHIELDED, DayStatus.NEUTRAL -> Unit
        }
        statuses[day] = status
        day = day.plus(1, DateTimeUnit.DAY)
    }

    return StreakInfo(
        current = current,
        best = best,
        shieldUsedThisWeek = weekStart(today) in weeksWithShieldUsed,
        statuses = statuses,
    )
}

/** Lunes de la semana de [date]. */
fun weekStart(date: LocalDate): LocalDate =
    date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
