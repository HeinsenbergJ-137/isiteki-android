package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Completion
import com.isiteki.app.domain.model.Difficulty
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// Reglas de XP, niveles y racha. Funciones puras: sin Android ni reloj del sistema.

/** XP que otorga completar una misión según su dificultad. */
fun xpFor(difficulty: Difficulty): Int = when (difficulty) {
    Difficulty.EASY -> 10
    Difficulty.MEDIUM -> 20
    Difficulty.HARD -> 30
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
)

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

/** Nivel global: toda la XP sumada. */
fun globalLevel(completions: Collection<Completion>): LevelInfo =
    levelFromXp(completions.sumOf { it.xp })

/**
 * Nivel por área, con la misma fórmula que el global. Devuelve todas las áreas,
 * también las que aún no tienen XP (nivel 1).
 *
 * @param missionAreas área de cada misión, por id. Las completions de misiones
 * desconocidas se ignoran.
 */
fun areaLevels(
    completions: Collection<Completion>,
    missionAreas: Map<Long, Area>,
): Map<Area, LevelInfo> {
    val xpByArea = completions
        .mapNotNull { c -> missionAreas[c.missionId]?.let { it to c.xp } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, xps) -> xps.sum() }
    return Area.entries.associateWith { levelFromXp(xpByArea[it] ?: 0) }
}

/**
 * @property current racha actual en días cumplidos.
 * @property best mejor racha histórica.
 * @property shieldUsedThisWeek si el escudo de la semana de `today` ya se gastó.
 */
data class StreakInfo(
    val current: Int,
    val best: Int,
    val shieldUsedThisWeek: Boolean,
)

/**
 * Calcula la racha.
 *
 * - Un día cuenta si se completó **al menos 1 misión** ese día.
 * - Hay 1 escudo por semana (lunes a domingo). Salva automáticamente el primer día
 *   fallado de la semana si hay una racha activa: la racha no se rompe, pero ese día
 *   no suma.
 * - Los días sin misiones programadas ([isScheduledDay] = false) son neutros: no suman
 *   ni rompen (salvo que se complete algo, que sí suma).
 * - `today` todavía no ha terminado: si no tiene misiones completadas, no rompe la racha.
 *
 * @param completionDates fechas con al menos una misión completada (se admiten duplicados).
 */
fun computeStreak(
    completionDates: Collection<LocalDate>,
    today: LocalDate,
    isScheduledDay: (LocalDate) -> Boolean = { true },
): StreakInfo {
    val done = completionDates.filter { it <= today }.toSet()
    val first = done.minOrNull() ?: return StreakInfo(current = 0, best = 0, shieldUsedThisWeek = false)

    var current = 0
    var best = 0
    val weeksWithShieldUsed = mutableSetOf<LocalDate>()

    var day = first
    while (day <= today) {
        when {
            day in done -> {
                current++
                best = maxOf(best, current)
            }
            day == today -> Unit // Día en curso: aún puede completarse.
            !isScheduledDay(day) -> Unit // Día neutro.
            current > 0 && weekStart(day) !in weeksWithShieldUsed -> {
                weeksWithShieldUsed += weekStart(day) // El escudo salva el día.
            }
            else -> current = 0
        }
        day = day.plus(1, DateTimeUnit.DAY)
    }

    return StreakInfo(
        current = current,
        best = best,
        shieldUsedThisWeek = weekStart(today) in weeksWithShieldUsed,
    )
}

/** Lunes de la semana de [date]. */
internal fun weekStart(date: LocalDate): LocalDate =
    date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
