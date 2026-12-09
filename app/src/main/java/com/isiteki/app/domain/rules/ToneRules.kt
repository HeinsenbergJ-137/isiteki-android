package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.Profile
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

// Textos de producto que dependen del momento (D-015) y tono por momento (D-036): duro, normal y
// sereno, que manda sobre los otros dos (D-037). Secos y en segunda persona. Hoy sigue limpio (D-030):
// el tono solo se oye en los avisos y en la línea tras confirmar la revisión.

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

// ---- Tono por momento (D-036) ----

/** Tono de los avisos y de la línea tras la revisión. */
enum class Tone {
    /** Modo duro activado. */
    HARD,
    NORMAL,

    /** Modo sereno (D-037): manda sobre los otros dos. */
    SERENE,
}

/** El tono del momento: sereno si está activo; si no, duro o normal según el ajuste. */
fun toneFor(hardMode: Boolean, serene: Boolean): Tone = when {
    serene -> Tone.SERENE
    hardMode -> Tone.HARD
    else -> Tone.NORMAL
}

/** Semana de vida [week] de [total] (reloj de vida, D-015). */
data class LifeWeek(val week: Int, val total: Int)

/** Semana de vida de [date] según el perfil, o `null` sin fecha de nacimiento (o si [date] es anterior). */
fun lifeWeekOf(profile: Profile, date: LocalDate): LifeWeek? = profile.birthDate?.takeIf { it <= date }
    ?.let { LifeWeek(weekOfLife(it, date), totalLifeWeeks(profile.lifeHorizonYears)) }

/** Aviso de la noche con racha 0, en duro y normal: no hay racha que salvar. */
const val NEW_STREAK_EVENING = "Un hábito y empiezas una racha nueva."

/**
 * Aviso de la mañana (D-029):
 * - duro: `Semana 1.534 de 4.160. Esta no vuelve. Revisión y plan · 1 min.` (sin nacimiento,
 *   `Esta semana no vuelve. Revisión y plan · 1 min.`);
 * - normal: `Revisión de ayer y plan de hoy · 1 min.`;
 * - sereno: `Cuando quieras: revisión y plan · 1 min.`
 */
fun morningReminderText(tone: Tone, lifeWeek: LifeWeek?): String = when (tone) {
    Tone.HARD -> "${lifeWeek?.let { "${lifeWeekText(it.week, it.total)}. Esta no vuelve." } ?: HARD_MODE_HEADER} Revisión y plan · 1 min."
    Tone.NORMAL -> "Revisión de ayer y plan de hoy · 1 min."
    Tone.SERENE -> "Cuando quieras: revisión y plan · 1 min."
}

/**
 * Aviso de la noche (D-029: solo si hoy no hay nada y queda un compromiso):
 * - duro: `Hoy aún no cuenta. Un hábito salva la racha de 12.`;
 * - normal: `Un hábito basta para que hoy cuente.`;
 * - con racha 0, duro y normal: [NEW_STREAK_EVENING];
 * - sereno: `Si te apetece, uno pequeño basta: «Planificar el día».` con el pendiente de menos minutos
 *   ([sereneStartHabit]).
 *
 * @param streak racha actual (la de hoy sigue pendiente, así que es la que llega hasta ayer).
 */
fun eveningReminderText(tone: Tone, streak: Int, smallestPending: String?): String = when {
    tone == Tone.SERENE -> smallestPending?.let { "Si te apetece, uno pequeño basta: «$it»." } ?: "Si te apetece, uno pequeño basta."
    streak == 0 -> NEW_STREAK_EVENING
    tone == Tone.HARD -> "$TODAY_NOT_COUNTING_YET Un hábito salva la racha de $streak."
    else -> ONE_HABIT_IS_ENOUGH
}

/**
 * Lo que decide la línea tras confirmar la revisión ([afterReviewLine]).
 *
 * @param reviewedMinutes minutos registrados en el día revisado (ayer): más de 0 es que contó.
 * @param record récord de racha.
 * @param newWeekAfterGray hoy es lunes y la semana revisada no contó ([isWeekAfterGray]).
 * @param lifeWeek semana de vida de hoy, o `null` sin nacimiento.
 */
data class AfterReview(val reviewedMinutes: Long, val record: Int, val newWeekAfterGray: Boolean, val lifeWeek: LifeWeek?)

/**
 * Datos de [AfterReview] para la revisión de [reviewed] confirmada en [today], con los registros ya
 * escritos (las correcciones de la revisión incluidas).
 */
fun afterReview(
    profile: Profile,
    habits: Collection<HabitWithSchedules>,
    logs: Collection<HabitLog>,
    reviewed: LocalDate,
    today: LocalDate,
    record: Int,
): AfterReview = AfterReview(
    reviewedMinutes = minutesOn(earnedLogs(logs, today), reviewed),
    record = record,
    newWeekAfterGray = isWeekAfterGray(profile, habits, logs, today),
    lifeWeek = lifeWeekOf(profile, today),
)

/** Si [today] es lunes y la semana anterior, ya cerrada, no contó (por debajo del 70 % o sin registros). */
fun isWeekAfterGray(profile: Profile, habits: Collection<HabitWithSchedules>, logs: Collection<HabitLog>, today: LocalDate): Boolean {
    if (today != weekStart(today)) return false
    val state = weekState(habits, logs, today.minus(7, DateTimeUnit.DAY), today, profile.startDate)
    return state == WeekState.NOT_COUNTED || state == WeekState.UNLOGGED
}

/**
 * Línea de 3 s (`SystemNotice`) tras confirmar la revisión (D-036). El lunes tras una semana que no
 * contó manda la de la semana; si no, la de ayer:
 * - semana: duro `Semana gris. Empieza la 1.535.` (sin nacimiento `Semana gris. Empieza otra.`), normal
 *   `Semana nueva. Empieza la 1.535.` (o `Empieza otra.`), sereno `Semana nueva. Sin prisa.`;
 * - ayer contó: `Ayer contó. +2 h 10 min.` en los tres;
 * - ayer no contó: `Ayer no contó. Tu récord sigue en 23. Hoy, uno.` (sin récord aún, `Ayer no contó.
 *   Hoy, uno.`), sereno `Ayer fue ayer. Hoy, uno pequeño.`
 */
fun afterReviewLine(tone: Tone, facts: AfterReview): String {
    if (facts.newWeekAfterGray) {
        val next = facts.lifeWeek?.let { "Empieza la ${formatThousands(it.week)}." } ?: "Empieza otra."
        return when (tone) {
            Tone.HARD -> "Semana gris. $next"
            Tone.NORMAL -> "Semana nueva. $next"
            Tone.SERENE -> "Semana nueva. Sin prisa."
        }
    }
    return when {
        facts.reviewedMinutes > 0 -> "Ayer contó. +${formatDuration(facts.reviewedMinutes)}."
        tone == Tone.SERENE -> "Ayer fue ayer. Hoy, uno pequeño."
        facts.record > 0 -> "Ayer no contó. Tu récord sigue en ${facts.record}. Hoy, uno."
        else -> "Ayer no contó. Hoy, uno."
    }
}
