package com.isiteki.app.domain.rules

// Rangos por área (idea 6 del buzón, D-039). Funciones puras. El rango solo acompaña al nivel de
// área: no es un hito, no se celebra (ya lo hace el nivel, D-034) y no da ni quita nada.

/**
 * Rango de un área por tramos de su nivel (curva de área de `TimeRules.kt`, 2,5 h · L · (L − 1)).
 * [DOMINIO] manda sobre la letra desde [MASTERY_MINUTES] (1.000 h).
 *
 * @property label lo que se pinta junto al nivel (`NV 07 · C`) o en su lugar (`DOMINIO`).
 */
enum class AreaRank(val label: String) {
    /** Niveles 1 a 3 (menos de 30 h). */
    E("E"),

    /** Niveles 4 a 6 (desde 30 h). */
    D("D"),

    /** Niveles 7 a 9 (desde 105 h). */
    C("C"),

    /** Niveles 10 a 13 (desde 225 h). */
    B("B"),

    /** Niveles 14 a 17 (desde 455 h). */
    A("A"),

    /** Nivel 18 en adelante (desde 765 h). */
    S("S"),

    /** 1.000 h o más en el área. */
    DOMINIO("DOMINIO"),
}

/**
 * Rango de un área con nivel [level] y [totalMinutes] acumulados. Los minutos solo deciden el
 * DOMINIO (se comparan exactos, como los límites de nivel); la letra sale del nivel.
 */
fun areaRank(level: Int, totalMinutes: Long): AreaRank {
    require(level >= 1) { "El nivel mínimo es 1" }
    require(totalMinutes >= 0) { "El tiempo no puede ser negativo" }
    return when {
        totalMinutes >= MASTERY_MINUTES -> AreaRank.DOMINIO
        level >= 18 -> AreaRank.S
        level >= 14 -> AreaRank.A
        level >= 10 -> AreaRank.B
        level >= 7 -> AreaRank.C
        level >= 4 -> AreaRank.D
        else -> AreaRank.E
    }
}

/** Rango de un área a partir de su [LevelInfo] (curva de área). */
fun areaRank(info: LevelInfo): AreaRank = areaRank(info.level, info.totalMinutes)
