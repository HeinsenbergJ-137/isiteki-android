package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import kotlinx.datetime.LocalDate

// Tiempo invertido (D-015): cada hábito vale unos minutos que se congelan al marcar. Las horas
// por área solo suben con progreso real. Funciones puras: sin Android ni reloj del sistema.
// Todo se calcula en minutos enteros para no arrastrar errores de coma flotante.

/** Minutos que puede valer un hábito: de 5 a 240, en pasos de 5. */
const val HABIT_MINUTES_MIN = 5
const val HABIT_MINUTES_MAX = 240
const val HABIT_MINUTES_STEP = 5

/** Tamaños rápidos para hábitos sin duración real. */
const val SIZE_SMALL_MINUTES = 10
const val SIZE_MEDIUM_MINUTES = 30
const val SIZE_LARGE_MINUTES = 60

/** Si [minutes] es un valor admitido para un hábito. */
fun isValidHabitMinutes(minutes: Int): Boolean =
    minutes in HABIT_MINUTES_MIN..HABIT_MINUTES_MAX && minutes % HABIT_MINUTES_STEP == 0

/**
 * Minutos que se muestran para un hábito en un día: los congelados en su registro si ya está hecho,
 * o los que vale hoy si aún no. Así cambiar su valor nunca reescribe lo ya ganado.
 */
fun habitMinutes(currentMinutes: Int, log: HabitLog?): Int = log?.minutes ?: currentMinutes

/**
 * Registros que ya cuentan vistos desde [today]: los de fecha posterior (reloj que retrocede o
 * cambio de zona horaria) no cuentan hasta que llegue su día (D-011).
 */
fun earnedLogs(logs: Collection<HabitLog>, today: LocalDate): List<HabitLog> = logs.filter { it.localDate <= today }

fun totalMinutes(logs: Collection<HabitLog>): Long = logs.sumOf { it.minutes.toLong() }

/** Minutos registrados en [date]. */
fun minutesOn(logs: Collection<HabitLog>, date: LocalDate): Long = totalMinutes(logs.filter { it.localDate == date })

/** Minutos por área (todas las áreas, también las que no tienen nada), con el área congelada en el registro. */
fun minutesByArea(logs: Collection<HabitLog>): Map<Area, Long> {
    val byArea = logs.groupBy { it.areaAtLog }.mapValues { (_, l) -> totalMinutes(l) }
    return Area.entries.associateWith { byArea[it] ?: 0L }
}

/**
 * Curva de niveles: para llegar al nivel L hacen falta `factor · L · (L − 1)` horas.
 * Área: 2,5 (nivel 2 = 5 h, 3 = 15 h, 4 = 30 h, 5 = 50 h…). Global: 10.
 */
enum class LevelCurve(private val minutesFactor: Long) {
    /** 2,5 h · L · (L − 1) = 150 min · L · (L − 1). */
    AREA(150),

    /** 10 h · L · (L − 1) = 600 min · L · (L − 1). */
    GLOBAL(600),
    ;

    /** Minutos acumulados necesarios para llegar a [level]. */
    fun minutesToReach(level: Int): Long {
        require(level >= 1) { "El nivel mínimo es 1" }
        return minutesFactor * level * (level - 1)
    }
}

/** Desde 1.000 h en un área, su nivel se muestra como «DOMINIO». */
const val MASTERY_MINUTES = 1_000L * 60

/**
 * Nivel alcanzado con [totalMinutes].
 *
 * @property level nivel actual (empieza en 1).
 * @property totalMinutes minutos acumulados.
 * @property levelStartMinutes minutos con los que se llegó a [level].
 * @property nextLevelMinutes minutos necesarios para llegar a `level + 1`.
 * @property isMastery 1.000 h o más (solo en la curva de área).
 */
data class LevelInfo(
    val level: Int,
    val totalMinutes: Long,
    val levelStartMinutes: Long,
    val nextLevelMinutes: Long,
    val isMastery: Boolean = false,
) {
    /** Minutos dentro del nivel actual. */
    val minutesIntoLevel: Long get() = totalMinutes - levelStartMinutes

    /** Minutos que cuesta el nivel actual entero. */
    val minutesForLevel: Long get() = nextLevelMinutes - levelStartMinutes

    /** Minutos que faltan para el siguiente nivel. */
    val minutesToNext: Long get() = nextLevelMinutes - totalMinutes

    /** Progreso dentro del nivel, de 0 a 1. */
    val progress: Float get() = minutesIntoLevel.toFloat() / minutesForLevel
}

fun levelFor(totalMinutes: Long, curve: LevelCurve): LevelInfo {
    require(totalMinutes >= 0) { "El tiempo no puede ser negativo" }
    var level = 1
    while (totalMinutes >= curve.minutesToReach(level + 1)) level++
    return LevelInfo(
        level = level,
        totalMinutes = totalMinutes,
        levelStartMinutes = curve.minutesToReach(level),
        nextLevelMinutes = curve.minutesToReach(level + 1),
        isMastery = curve == LevelCurve.AREA && totalMinutes >= MASTERY_MINUTES,
    )
}

/** Nivel global visto desde [today]: todas las horas ya ganadas (D-011). */
fun globalLevel(logs: Collection<HabitLog>, today: LocalDate): LevelInfo =
    levelFor(totalMinutes(earnedLogs(logs, today)), LevelCurve.GLOBAL)

/** Nivel de cada área visto desde [today], con el área congelada en el registro (D-011). */
fun areaLevels(logs: Collection<HabitLog>, today: LocalDate): Map<Area, LevelInfo> =
    minutesByArea(earnedLogs(logs, today)).mapValues { (_, m) -> levelFor(m, LevelCurve.AREA) }

// ---- Formato del tiempo (texto de producto fijado por la especificación de la Fase 3) ----

/**
 * Horas acumuladas, redondeadas al más cercano (Fase 3, §1.3): enteras desde 10 h y con 1 decimal
 * (coma) por debajo: `42 h`, `2,5 h`, `0,1 h`. Los límites de nivel se comparan en minutos exactos.
 */
fun formatHours(minutes: Long): String {
    require(minutes >= 0) { "El tiempo no puede ser negativo" }
    return if (minutes >= 570) { // 9,5 h ya se redondea a 10 h: desde ahí, enteras
        "${(minutes + 30) / 60} h"
    } else {
        val tenths = (minutes + 3) / 6 // décimas de hora, al más cercano
        if (tenths % 10 == 0L) "${tenths / 10} h" else "${tenths / 10},${tenths % 10} h"
    }
}

/**
 * Horas hechas: como [formatHours] pero **redondeando hacia abajo** (AGENTS.md): enteras desde 10 h y
 * con 1 decimal por debajo. 20 h 35 min es `20 h`, nunca `21 h`; 9 h 59 min es `9,9 h`.
 */
fun formatHoursDone(minutes: Long): String {
    require(minutes >= 0) { "El tiempo no puede ser negativo" }
    return if (minutes >= 600) {
        "${minutes / 60} h"
    } else {
        val tenths = minutes / 6 // décimas de hora, hacia abajo
        if (tenths % 10 == 0L) "${tenths / 10} h" else "${tenths / 10},${tenths % 10} h"
    }
}

/**
 * Horas que faltan: como [formatHours] pero **redondeando hacia arriba**, para no decir nunca
 * «te faltan 0 h» si aún falta algo.
 */
fun formatHoursLeft(minutes: Long): String {
    require(minutes >= 0) { "El tiempo no puede ser negativo" }
    return if (minutes >= 600) {
        "${(minutes + 59) / 60} h"
    } else {
        val tenths = (minutes + 5) / 6 // décimas de hora, hacia arriba
        if (tenths % 10 == 0L) "${tenths / 10} h" else "${tenths / 10},${tenths % 10} h"
    }
}

/** Duración corta: `45 min`, `2 h`, `1 h 25 min`. */
fun formatDuration(minutes: Long): String {
    require(minutes >= 0) { "El tiempo no puede ser negativo" }
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0L -> "$m min"
        m == 0L -> "$h h"
        else -> "$h h $m min"
    }
}

/** `te faltan 8 h para el 5`, o `DOMINIO` desde 1.000 h. */
fun levelRemainingText(info: LevelInfo): String =
    if (info.isMastery) "DOMINIO" else "te faltan ${formatHoursLeft(info.minutesToNext)} para el ${info.level + 1}"

/** `Cuerpo 42 h · nivel 4 · te faltan 8 h para el 5` (o `Mente 1000 h · DOMINIO`). */
fun areaProgressText(area: Area, info: LevelInfo): String {
    val hours = "${area.displayName} ${formatHours(info.totalMinutes)}"
    return if (info.isMastery) "$hours · DOMINIO" else "$hours · nivel ${info.level} · ${levelRemainingText(info)}"
}

/** `Nivel 7 · te faltan 6 h para el 8`. */
fun globalProgressText(info: LevelInfo): String = "Nivel ${info.level} · ${levelRemainingText(info)}"
