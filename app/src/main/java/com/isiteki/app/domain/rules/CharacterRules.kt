package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// Personaje frente al yo futuro (D-033). Funciones puras.

/**
 * Camino recorrido hacia el yo futuro: [doneMinutes] de [goalMinutes].
 *
 * @property percent % entero, redondeado hacia abajo (`18 %`): no se muestra un 100 % sin llegar.
 */
data class FutureSelfProgress(val doneMinutes: Long, val goalMinutes: Long) {
    val fraction: Float get() = doneMinutes.toFloat() / goalMinutes
    val percent: Int get() = (doneMinutes * 100 / goalMinutes).toInt()
}

/**
 * % del camino hacia el yo futuro (D-033): por cada área **con frase**, `min(horas del área, meta del
 * área)`, sumado y dividido entre la suma de sus metas. Las horas de más en un área no compensan las
 * que faltan en otra. Un área sin frase no cuenta, ni en lo hecho ni en la meta. Sin ninguna frase,
 * `null`: Personaje muestra `Define tu yo futuro` en lugar de la silueta.
 *
 * @param areaMinutes minutos ganados por área (con el área congelada en cada registro, D-015).
 */
fun futureSelfProgress(futureSelf: Collection<FutureSelf>, areaMinutes: Map<Area, Long>): FutureSelfProgress? {
    val withPhrase = futureSelf.filter { it.phrase.isNotBlank() && it.goalHours > 0 }
    if (withPhrase.isEmpty()) return null
    val goal = withPhrase.sumOf { it.goalHours * 60L }
    val done = withPhrase.sumOf { minOf(areaMinutes[it.area] ?: 0L, it.goalHours * 60L) }
    return FutureSelfProgress(done, goal)
}

/**
 * Partículas cuadradas que orbitan la silueta de TÚ HOY según el nivel global (D-033): niveles 1 a 4
 * ninguna, 5 a 9 seis, 10 a 19 doce y desde el 20 veinte con un halo. Nada aleatorio: las posiciones
 * salen del nivel.
 */
data class CharacterParticles(val count: Int, val halo: Boolean = false)

fun particlesFor(globalLevel: Int): CharacterParticles = when {
    globalLevel < 5 -> CharacterParticles(0)
    globalLevel < 10 -> CharacterParticles(6)
    globalLevel < 20 -> CharacterParticles(12)
    else -> CharacterParticles(20, halo = true)
}

/** Si llegar al nivel global [level] desbloquea partículas nuevas (la celebración grande las muestra). */
fun unlocksParticles(level: Int): Boolean = level > 1 && particlesFor(level) != particlesFor(level - 1)

/** Minutos ganados con un hábito en un área: `Entrenar · 38 h`. */
data class HabitMinutes(val habitId: String, val title: String, val minutes: Long)

/**
 * Horas de cada hábito en [area] vistas desde [today] (Personaje, área desplegada): solo los registros
 * ya ganados (D-011) cuya **área congelada** es [area] (D-015), así un hábito que cambió de área reparte
 * sus horas entre las dos. De más a menos minutos; a igualdad, en el orden del usuario. Los hábitos sin
 * minutos en el área no salen.
 */
fun habitMinutesInArea(
    habits: Collection<HabitWithSchedules>,
    logs: Collection<HabitLog>,
    area: Area,
    today: LocalDate,
): List<HabitMinutes> {
    val byHabit = earnedLogs(logs, today).filter { it.areaAtLog == area }.groupBy { it.habitId }
    return habits.map { it.habit }
        .filter { it.id in byHabit }
        .sortedWith(compareByDescending<Habit> { totalMinutes(byHabit.getValue(it.id)) }.thenBy { it.sortOrder })
        .map { HabitMinutes(it.id, it.title, totalMinutes(byHabit.getValue(it.id))) }
}

/** Días de `Últimos 30 días: 11 h`. */
const val RECENT_AREA_DAYS = 30

/** Minutos ganados en [area] en los últimos [days] días, hoy incluido, con el área congelada (D-015). */
fun recentAreaMinutes(logs: Collection<HabitLog>, area: Area, today: LocalDate, days: Int = RECENT_AREA_DAYS): Long {
    val from = today.minus(days - 1, DateTimeUnit.DAY)
    return totalMinutes(earnedLogs(logs, today).filter { it.areaAtLog == area && it.localDate >= from })
}

/**
 * Récords de las semanas (Personaje): `MEJOR SEMANA 96 %` y `SEMANAS QUE CONTARON 14`.
 *
 * @property bestPercent mejor % de una semana cerrada, o `null` si aún no se cerró ninguna con algo esperado.
 * @property counted semanas cerradas que llegaron al 70 % ([WeekCompletion.counts]).
 */
data class WeekRecords(val bestPercent: Int?, val counted: Int)

/**
 * [WeekRecords] de las semanas **cerradas** (su domingo es anterior a [today]) desde la de [startDate],
 * con los registros ya ganados (D-011). La semana en curso no cuenta hasta cerrarse.
 */
fun weekRecords(habits: Collection<HabitWithSchedules>, logs: Collection<HabitLog>, startDate: LocalDate, today: LocalDate): WeekRecords {
    val earned = earnedLogs(logs, today)
    var best: Int? = null
    var counted = 0
    var monday = weekStart(startDate)
    while (monday.plus(6, DateTimeUnit.DAY) < today) {
        val week = weekCompletion(habits, earned, monday)
        week.percent?.let { p -> best = maxOf(best ?: p, p) }
        if (week.counts) counted++
        monday = monday.plus(7, DateTimeUnit.DAY)
    }
    return WeekRecords(best, counted)
}
