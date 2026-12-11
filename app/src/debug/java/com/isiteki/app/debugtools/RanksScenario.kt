package com.isiteki.app.debugtools

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.LifeMark
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.MonthReflection
import com.isiteki.app.domain.rules.EVERY_DAY
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth

// Escenario «Rangos y marcas» (Fase 8.2, D-039): rangos por área, protagonista, fechas marcadas en
// VIDA y la reflexión del mes anterior. Nada de esto da horas ni toca la racha.

/** Días de historial hasta ayer: «Entrenar» a 4 h diarias pasa de 1.000 h (DOMINIO). */
internal const val RANKS_HISTORY_DAYS = 260

/**
 * 4 hábitos diarios desde hace [RANKS_HISTORY_DAYS] días, hoy sin marcar:
 * - Cuerpo, «Entrenar» 240 min todos los días: 1.040 h → DOMINIO.
 * - Mente, «Leer» 60 min todos los días: 260 h → B (nivel 10). Es el protagonista del mes.
 * - Profesión, «Estudiar» 120 min los últimos 60 días: 120 h → C (nivel 7).
 * - Familia, «Llamar a casa» 30 min los últimos 20 días: 10 h → E (nivel 2).
 * El mes anterior tiene la reflexión `[FOCO 7 · ENERGÍA 5 · AVANCE 8]` y VIDA, 3 fechas marcadas
 * (una pasada, una de este año y una futura). Lo ya alcanzado se guarda como celebrado al cargar.
 */
internal fun ranksAndMarks(realToday: LocalDate): ScenarioData {
    val today = realToday
    val start = today.minusDays(RANKS_HISTORY_DAYS)
    val train = habit("Entrenar", Area.BODY, 240, start, EVERY_DAY, order = 0)
    val read = habit("Leer", Area.MIND, 60, start, EVERY_DAY, order = 1)
    val study = habit("Estudiar", Area.CAREER, 120, start, EVERY_DAY, order = 2)
    val call = habit("Llamar a casa", Area.FAMILY, 30, start, EVERY_DAY, order = 3)
    val logs = mutableListOf<HabitLog>()
    var day = start
    while (day < today) {
        logs += log(train, day)
        logs += log(read, day)
        if (day >= today.minusDays(60)) logs += log(study, day)
        if (day >= today.minusDays(20)) logs += log(call, day)
        day = day.plusDays(1)
    }
    val month = today.yearMonth
    return ScenarioData(
        today = today,
        profile = ScenarioProfile(startDate = start),
        habits = listOf(train, read, study, call),
        logs = logs,
        monthPlans = listOf(
            MonthPlan(month.minusMonth(), mantra = "Una cosa a la vez.", reflection = MonthReflection(7, 5, 8)),
            MonthPlan(month, leadHabitId = read.habit.id),
        ),
        lifeMarks = listOf(
            LifeMark("escenario-marca-1", LocalDate(2013, 9, 2), "Primer día de universidad"),
            LifeMark("escenario-marca-2", LocalDate(today.year, 3, 12), "Cumpleaños de mamá"),
            LifeMark("escenario-marca-3", today.plusDays(45), "Viaje"),
        ),
    )
}
