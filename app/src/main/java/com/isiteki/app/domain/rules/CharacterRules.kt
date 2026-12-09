package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf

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
