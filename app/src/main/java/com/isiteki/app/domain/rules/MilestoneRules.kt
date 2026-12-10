package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import kotlinx.datetime.LocalDate

// Hitos de la celebración grande (D-034). Funciones puras: qué hitos están alcanzados y desde qué día,
// cuáles se guardan sin mostrarse (la primera vez) y en qué orden se celebran los pendientes.

/** Rachas que son hito antes de las centenas: 7, 30 y 66 días. Después, 100 y cada 100 más. */
val STREAK_MILESTONES: List<Int> = listOf(7, 30, 66)

/** Desde 100 días, cada cuántos hay un hito de racha. */
const val STREAK_MILESTONE_STEP = 100

/** Valor de un hito [MilestoneType.MASTERY]: las horas del DOMINIO. */
const val MASTERY_HOURS = 1_000

/** Si una racha de [days] días es un hito: 7, 30, 66, 100, 200, 300… */
fun isStreakMilestone(days: Int): Boolean = days in STREAK_MILESTONES || (days > 0 && days % STREAK_MILESTONE_STEP == 0)

/**
 * Todos los hitos alcanzados con los registros ya ganados en [today] ([earnedLogs], D-011), cada uno
 * con el **primer** día en que se alcanzó y `celebrated = false`:
 * - nivel global 2 en adelante, con todas las horas (curva global, D-015);
 * - nivel de cada área 2 en adelante, con el área congelada en cada registro;
 * - DOMINIO de un área al llegar a 1.000 h;
 * - racha de 7, 30, 66, 100 y cada 100 días, según [streak] (la de `computeProgress` en [today]).
 *   Cuenta la mejor racha alcanzada, no solo la actual: una racha rota no borra el hito.
 *
 * Desmarcar puede hacer que un hito deje de estar alcanzado; volver a marcar lo devuelve con su fecha nueva.
 */
fun achievedMilestones(logs: Collection<HabitLog>, streak: StreakInfo, today: LocalDate): List<Milestone> {
    val byDate = earnedLogs(logs, today).groupBy { it.localDate }.toSortedMap()
    val global = levelDates(byDate.mapValues { (_, l) -> totalMinutes(l) }, LevelCurve.GLOBAL)
        .map { (level, date) -> Milestone(MilestoneType.GLOBAL_LEVEL, level, null, date) }
    val areas = Area.entries.flatMap { area ->
        val minutes = byDate.mapValues { (_, l) -> totalMinutes(l.filter { it.areaAtLog == area }) }
        levelDates(minutes, LevelCurve.AREA).map { (level, date) -> Milestone(MilestoneType.AREA_LEVEL, level, area, date) } +
            listOfNotNull(masteryDate(minutes)?.let { Milestone(MilestoneType.MASTERY, MASTERY_HOURS, area, it) })
    }
    return global + areas + streakDates(streak).map { (days, date) -> Milestone(MilestoneType.STREAK, days, null, date) }
}

/** Primer día en que cada nivel desde el 2 se alcanzó con los minutos acumulados día a día. */
private fun levelDates(minutesByDate: Map<LocalDate, Long>, curve: LevelCurve): List<Pair<Int, LocalDate>> {
    val result = mutableListOf<Pair<Int, LocalDate>>()
    var total = 0L
    var level = 1
    minutesByDate.forEach { (date, minutes) ->
        total += minutes
        while (total >= curve.minutesToReach(level + 1)) {
            level++
            result += level to date
        }
    }
    return result
}

private fun masteryDate(minutesByDate: Map<LocalDate, Long>): LocalDate? {
    var total = 0L
    return minutesByDate.entries.firstOrNull { (_, minutes) ->
        total += minutes
        total >= MASTERY_MINUTES
    }?.key
}

/** Primer día en que la racha llegó a cada hito, recorriendo los estados de [streak] como `computeStreak`. */
private fun streakDates(streak: StreakInfo): List<Pair<Int, LocalDate>> {
    val result = linkedMapOf<Int, LocalDate>()
    var current = 0
    streak.statuses.toSortedMap().forEach { (date, status) ->
        when (status) {
            DayStatus.DONE -> {
                current++
                if (isStreakMilestone(current) && current !in result) result[current] = date
            }
            DayStatus.MISSED -> current = 0
            DayStatus.PENDING, DayStatus.SHIELDED, DayStatus.NEUTRAL -> Unit
        }
    }
    return result.toList()
}

/**
 * Filas de hitos que hay que escribir al evaluar [achieved] contra los ya guardados ([stored]):
 * - **Nuevos** (no guardados). La **primera vez** ([firstTime]: la migración a la v8 o un perfil nuevo)
 *   todos como `celebrated = true`, sin mostrarse: nadie ve 6 celebraciones seguidas al instalar la
 *   versión. Después, `celebrated = false`, salvo con [collapseLevels] si varios del mismo tipo y área
 *   son nuevos (dos niveles de golpe): solo se celebra el mayor y los menores se guardan ya celebrados.
 *   [collapseLevels] solo vale `true` en la evaluación **posterior** a un registro o una revisión, en su
 *   transacción (D-034): sus nuevos son exactamente los que cruzó esa operación. La reevaluación por
 *   fecha (abrir la app, registros futuros que pasan a contar, D-011) conserva todos los cruces.
 * - **Adelantados**: uno guardado cuyo primer cruce recalculado es anterior (un registro tardío en
 *   AYER), con su `achievedOn` nuevo y su `celebrated` de siempre. Nunca se atrasa.
 */
fun milestonesToStore(
    achieved: Collection<Milestone>,
    stored: Collection<Milestone>,
    firstTime: Boolean,
    collapseLevels: Boolean = false,
): List<Milestone> {
    val byId = stored.associateBy { it.id }
    val earlier = achieved.mapNotNull { a -> byId[a.id]?.takeIf { a.achievedOn < it.achievedOn }?.copy(achievedOn = a.achievedOn) }
    val fresh = achieved.filter { it.id !in byId }
    if (firstTime) return earlier + fresh.map { it.copy(celebrated = true) }
    if (!collapseLevels) return earlier + fresh
    val top = fresh.groupBy { it.type to it.area }.mapValues { (_, same) -> same.maxOf { it.value } }
    return earlier + fresh.map { it.copy(celebrated = it.value != top.getValue(it.type to it.area)) }
}

/** Prioridad en la cola: del más grande al más pequeño (D-034). */
private fun MilestoneType.rank(): Int = when (this) {
    MilestoneType.MASTERY -> 0
    MilestoneType.GLOBAL_LEVEL -> 1
    MilestoneType.STREAK -> 2
    MilestoneType.AREA_LEVEL -> 3
}

/** Orden de la cola: dominio, nivel global, racha y nivel de área; dentro de cada tipo, el mayor primero. */
val MILESTONE_ORDER: Comparator<Milestone> =
    compareBy<Milestone> { it.type.rank() }.thenByDescending { it.value }.thenBy { it.area?.ordinal ?: -1 }

/**
 * Cola de celebraciones: los hitos guardados sin celebrar que **siguen alcanzados** ([achievedIds]),
 * en [MILESTONE_ORDER]. Un hito que se deshizo al desmarcar (antes de verlo) no se muestra; si se
 * vuelve a alcanzar, sale entonces. Uno ya celebrado no vuelve nunca.
 */
fun celebrationQueue(stored: Collection<Milestone>, achievedIds: Set<String>): List<Milestone> =
    stored.filter { !it.celebrated && it.id in achievedIds }.sortedWith(MILESTONE_ORDER)

/** Texto principal y secundario de la celebración grande. */
data class MilestoneText(val title: String, val detail: String)

/**
 * Textos de la celebración de [m] (especificación de la Fase 8, §3):
 * `NIVEL 8` / `186 horas invertidas en tu vida.` · `CUERPO · NIVEL 5` / `50 h. Te faltan 25 h para el 6.` ·
 * `30 DÍAS` / `Un mes sin romper la cadena.` · `DOMINIO · MENTE` / `1.000 horas. Esto ya es parte de ti.`
 *
 * Las horas hechas se redondean hacia abajo ([formatHoursDone]) y las que faltan hacia arriba
 * ([formatHoursLeft]): nunca se anuncia una hora que aún no tienes.
 *
 * @param totalMinutes todas las horas ganadas (nivel global).
 * @param areaMinutes horas ganadas del área de [m] (nivel de área).
 */
fun milestoneText(m: Milestone, totalMinutes: Long, areaMinutes: Long): MilestoneText {
    val areaName = m.area?.displayName?.uppercase().orEmpty()
    return when (m.type) {
        MilestoneType.GLOBAL_LEVEL ->
            MilestoneText("NIVEL ${m.value}", "${formatHoursDone(totalMinutes).removeSuffix(" h")} horas invertidas en tu vida.")
        MilestoneType.AREA_LEVEL -> {
            val left = (LevelCurve.AREA.minutesToReach(m.value + 1) - areaMinutes).coerceAtLeast(0)
            MilestoneText(
                "$areaName · NIVEL ${m.value}",
                "${formatHoursDone(areaMinutes)}. Te faltan ${formatHoursLeft(left)} para el ${m.value + 1}.",
            )
        }
        MilestoneType.STREAK -> MilestoneText("${m.value} DÍAS", streakMilestoneDetail(m.value))
        MilestoneType.MASTERY -> MilestoneText("DOMINIO · $areaName", "${formatThousands(MASTERY_HOURS)} horas. Esto ya es parte de ti.")
    }
}

private fun streakMilestoneDetail(days: Int): String = when (days) {
    7 -> "Una semana entera. Ya no es suerte."
    30 -> "Un mes sin romper la cadena."
    66 -> "La media para que un hábito sea automático. Lo has hecho."
    100 -> "Tres cifras."
    else -> "Sigues."
}
