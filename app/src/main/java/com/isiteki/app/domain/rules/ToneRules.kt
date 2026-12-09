package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.LocalDate

// Textos de producto que dependen del momento (D-015). La Fase 5 añade el tono completo
// (duro, normal y sereno); aquí solo los que ya usa la pantalla Hoy. Secos y en segunda persona.

/** Al cumplir: `+45 min a Cuerpo. Esto se queda.` Igual en todos los modos. */
fun completionMessage(minutes: Int, area: Area): String = "+${formatDuration(minutes.toLong())} a ${area.displayName}. Esto se queda."

/** Al marcar ayer desde la pestaña AYER: `+45 min a Cuerpo. Tarde, pero cuenta.` Recompensa menor que a tiempo. */
fun lateCompletionMessage(minutes: Int, area: Area): String =
    "+${formatDuration(minutes.toLong())} a ${area.displayName}. Tarde, pero cuenta."

/** Pestaña AYER en solo lectura (revisión confirmada, D-003). */
const val YESTERDAY_CLOSED = "Ayer ya está cerrado."

/** Línea del modo duro bajo la cabecera de Hoy. */
const val HARD_MODE_HEADER = "Esta semana no vuelve."

/** Aviso de la noche en modo normal si hoy aún no hay nada cumplido (D-029); Hoy no lo muestra. */
const val ONE_HABIT_IS_ENOUGH = "Un hábito basta para que hoy cuente."

/** Aviso de la noche en modo duro si hoy aún no hay nada cumplido (D-029). */
const val TODAY_NOT_COUNTING_YET = "Hoy aún no cuenta."

/** Explicación de la racha (hoja inferior). */
val STREAK_EXPLANATION: List<String> = listOf(
    "Tu racha sube cada día que cumples al menos 1 hábito.",
    "Tienes 1 escudo por semana: salva un día fallado él solo.",
    "Tu récord no se pierde nunca.",
)

/**
 * Ejemplo del paso «Modo duro» del onboarding: cómo te hablará Hoy con el modo duro activado o no.
 * `Semana 1.534 de 4.160. Esta no vuelve. Hoy tocan 4 hábitos.` · `Hoy tocan 4 hábitos. Empieza por el más fácil.`
 * Sin semana de vida (sin fecha), el modo duro empieza por `Esta semana no vuelve.`
 *
 * @param habitsToday hábitos elegidos que tocan hoy ([habitsDueOn]), no el total elegido.
 */
fun hardModeExample(hardMode: Boolean, lifeWeek: Int?, totalWeeks: Int, habitsToday: Int): String {
    val today = when (habitsToday) {
        0 -> "Hoy no toca ningún hábito."
        1 -> "Hoy toca 1 hábito."
        else -> "Hoy tocan $habitsToday hábitos."
    }
    if (!hardMode) return if (habitsToday == 0) "$today Mañana empiezas." else "$today Empieza por el más fácil."
    val week = lifeWeek?.let { "${lifeWeekText(it, totalWeeks)}. Esta no vuelve." } ?: HARD_MODE_HEADER
    return "$week $today"
}

/** Mensaje de la ventana de sistema al guardar un ajuste. */
const val SETTING_SAVED = "Ajuste guardado."

/**
 * Línea de evidencia de la celebración pequeña (D-030): un dato real, nunca una frase al azar.
 * - Primer registro del hábito: `Entrenar · primera vez.`
 * - Semanal ese día: `Llamar a mamá · 2 de 2 esta semana.` (objetivo exigible, semana parcial D-020;
 *   lo visible no pasa del objetivo, como en Hoy).
 * - Días fijos: `Entrenar · 9 de 11 este mes.` (registros / días programados del mes hasta [date],
 *   con su alta, archivo y versiones de programación).
 *
 * @param logs registros ya escritos, incluido el de [date].
 */
fun evidenceLine(item: HabitWithSchedules, logs: Collection<HabitLog>, date: LocalDate): String {
    val title = habitOn(item.habit, date).title
    val own = logs.filter { it.habitId == item.habit.id && it.localDate <= date }
    if (own.size <= 1) return "$title · primera vez."
    weeklyProgress(item, logs, date)?.let { return "$title · ${minOf(it.done, it.target)} de ${it.target} esta semana." }
    val days = daysOfMonth(date.year, date.month).filter { it <= date && isScheduled(item, it) }
    val doneDates = own.map { it.localDate }.toSet()
    return "$title · ${days.count { it in doneDates }} de ${days.size} este mes."
}

/** Celebración mediana al completar el día (D-030): `Día completo. +3 h 45 min.` */
fun fullDayMessage(minutes: Long): String = "Día completo. +${formatDuration(minutes)}."
