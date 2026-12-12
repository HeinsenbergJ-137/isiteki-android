package com.isiteki.app.debugtools

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.MonthGoal
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.dayCompletion
import com.isiteki.app.domain.rules.isScheduled
import com.isiteki.app.domain.rules.weekStart
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.yearMonth

// Escenario «Mes lleno» (Fase 6, D-031): un mes como el del cuaderno para ver Mes entero.

/** Días (desde el lunes de hace 4 semanas) sin ningún registro: rompen la racha pase lo que pase con el escudo. */
private val BlankDays = setOf(9, 10, 11)

private val MONDAY_TO_FRIDAY: Cadence = Cadence.Days(DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY)

private val BestOfDay = listOf(
    "Terminé la API de la fase 1.",
    "Cena larga con la familia.",
    "Corrí 10 km sin parar.",
    "Leí 40 páginas seguidas.",
    "Dormí sin el móvil en la habitación.",
)

/**
 * Domingo del escenario: el de la semana de [realToday], o uno o dos más tarde si cae antes del día 13,
 * para que el mes ya tenga noches de sobra para la frase de sueño (D-040) y un mes anterior con datos.
 */
internal fun fullMonthSunday(realToday: LocalDate): LocalDate {
    var sunday = sundayOf(realToday)
    while (sunday.day < FULL_MONTH_MIN_DAY) sunday = sunday.plusDays(7)
    return sunday
}

/** Día del mes desde el que el domingo de «Mes lleno» tiene 10 noches cerradas en su mes. */
private const val FULL_MONTH_MIN_DAY = 13

/**
 * Domingo, con 5 semanas de historia desde el lunes de hace 4 semanas (día 0) y hoy (día 34) sin
 * marcar. 6 hábitos de los 3 tipos, de días fijos y semanales, con huecos; los días 9 a 11 sin nada
 * (rompen la racha: un escudo salva como mucho uno). Racha 22 (días 12 a 33), récord 22, escudo
 * libre, semana al 73 % (22 de 30: cuenta). Revisiones con sueño todos los días (no los días en
 * blanco) hasta anteayer: ayer sigue abierto. El sueño acompaña a lo cumplido (7,5 h o más antes de
 * un día con el 75 % de lo fijo hecho, 6 h antes del resto), para que MES muestre la frase de sueño y
 * cumplimiento (D-040); noviembre tiene datos, así que sale FRENTE A NOVIEMBRE. Mantra y tres objetivos
 * del mes (el primero logrado) y «Entrenar» quitado el jueves de esta semana.
 */
internal fun fullMonth(realToday: LocalDate): ScenarioData {
    val today = fullMonthSunday(realToday)
    val start = weekStart(today).minusDays(28)
    val habits = listOf(
        habit("Planificar el día", Area.MIND, 10, start, EVERY_DAY, order = 0),
        habit("Entrenar", Area.BODY, 45, start, MONDAY_TO_SATURDAY, order = 1),
        habit("Trabajo profundo", Area.CAREER, 60, start, MONDAY_TO_FRIDAY, order = 2),
        habit("Leer", Area.MIND, 20, start, Cadence.TimesPerWeek(3), order = 3, type = HabitType.ASPIRATIONAL),
        habit("Llamar a casa", Area.FAMILY, 15, start, Cadence.TimesPerWeek(2), order = 4, type = HabitType.ASPIRATIONAL),
        habit("Sin pantallas tras las 23", Area.MIND, 30, start, EVERY_DAY, order = 5, type = HabitType.AVOID),
    )
    // Qué se hizo el día i (0 = lunes de hace 4 semanas): cada hábito con su propio hueco.
    val done: List<(Int) -> Boolean> = listOf(
        { i -> i % 5 != 2 },
        { i -> i % 4 != 3 },
        { i -> i % 3 != 1 },
        { i -> i % 7 in setOf(1, 3, 5) },
        { i -> i % 7 == 2 },
        { i -> i % 6 != 0 },
    )
    val logs = mutableListOf<HabitLog>()
    for (i in 0 until 34) {
        if (i in BlankDays) continue
        val day = start.plusDays(i)
        habits.forEachIndexed { h, item ->
            // Los semanales valen cualquier día; los de días fijos, solo los que tocan.
            val weekly = item.schedules.single().cadence is Cadence.TimesPerWeek
            if (done[h](i) && (weekly || isScheduled(item, day))) logs += log(item, day)
        }
    }
    val reviewed = (0 until 33).filter { it !in BlankDays }
    // La noche del día i termina el día i + 1 (D+1): duerme más antes de los días en que cumple.
    val sleep = { i: Int ->
        val wake = start.plusDays(i + 1)
        val completion = dayCompletion(habits, logs, wake)
        val good = completion.scheduled > 0 && completion.done * 4 >= completion.scheduled * 3
        if (good) 7.5f + (i % 3) * 0.5f else 6f - (i % 2) * 0.5f
    }
    return ScenarioData(
        today = today,
        profile = ScenarioProfile(startDate = start),
        habits = habits,
        logs = logs,
        reviews = reviewed.map { MorningReview(start.plusDays(it), sleepHours = sleep(it)) },
        dayPlans = listOf(DayPlan(habits[1].habit.id, start.plusDays(31), skipped = true)),
        dayNotes = (0 until 34).filter { it % 3 == 0 && it !in BlankDays }
            .map { DayNote(start.plusDays(it), BestOfDay[it % BestOfDay.size]) },
        monthPlans = listOf(
            MonthPlan(
                month = today.yearMonth,
                mantra = "Una cosa a la vez.",
                goals = listOf(
                    MonthGoal(0, "16 bloques de estudio", done = true),
                    MonthGoal(1, "Terminar la API", done = false),
                    MonthGoal(2, "Cena sin móvil 4 veces", done = false),
                ),
            ),
        ),
    )
}
