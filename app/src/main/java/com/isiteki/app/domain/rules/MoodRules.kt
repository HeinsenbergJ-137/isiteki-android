package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// Ánimo de la revisión de la mañana (D-035) y modo sereno (D-037). Funciones puras. El modo sereno no
// cambia ninguna regla: racha, horas, semana y avisos programados siguen igual; solo el tono.

const val MOOD_MIN = 1
const val MOOD_MAX = 5

/** Ánimo 1 o 2: bajo (`fatal` es el 1). */
const val LOW_MOOD_MAX = 2

/** Días naturales que dura el modo sereno, contando el de la revisión que lo activa. */
const val SERENE_DAYS = 3

/** Ánimo bajo sostenido: al menos tantas revisiones con ánimo bajo… */
const val LOW_MOOD_SUSTAINED_COUNT = 10

/** …en estos últimos días (hoy incluido). */
const val LOW_MOOD_WINDOW_DAYS = 14

/** Si [mood] es un ánimo válido (1 a 5). Sin ánimo no se confirma la revisión (D-035). */
fun isValidMood(mood: Int?): Boolean = mood != null && mood in MOOD_MIN..MOOD_MAX

fun isLowMood(mood: Int?): Boolean = mood != null && mood in MOOD_MIN..LOW_MOOD_MAX

/**
 * Día del ánimo de [review]: la mañana en que se hizo la revisión, el día siguiente al revisado
 * (`¿Cómo estás hoy?`).
 */
fun moodDay(review: MorningReview): LocalDate = review.reviewedDate.nextDay()

/**
 * Último día (incluido) del modo sereno visto desde [today], o `null` si hoy no está activo (D-037).
 *
 * Se activa con ánimo 1 o 2 en **dos revisiones seguidas** (seguidas entre las que tienen ánimo,
 * ordenadas por día; un ánimo de 3 o más en medio corta la serie) y dura [SERENE_DAYS] días naturales
 * desde el día de la segunda ([moodDay]): ese día y los dos siguientes; el cuarto ya no. Cada revisión
 * baja más dentro de la serie lo renueva desde su día. Un ánimo mejor no lo acorta. Las revisiones
 * posteriores a [today] (reloj que retrocede) no cuentan.
 */
fun sereneUntil(reviews: Collection<MorningReview>, today: LocalDate): LocalDate? {
    var previousLow = false
    var until: LocalDate? = null
    reviews.filter { it.mood != null && moodDay(it) <= today }.sortedBy { it.reviewedDate }.forEach { review ->
        val low = isLowMood(review.mood)
        if (low && previousLow) until = moodDay(review).plus(SERENE_DAYS - 1, DateTimeUnit.DAY)
        previousLow = low
    }
    return until?.takeIf { it >= today }
}

/** Si el modo sereno está activo en [today] ([sereneUntil]). */
fun isSerene(reviews: Collection<MorningReview>, today: LocalDate): Boolean = sereneUntil(reviews, today) != null

/**
 * Ánimo bajo sostenido (D-037): [LOW_MOOD_SUSTAINED_COUNT] o más revisiones con ánimo 1 o 2 cuyo día
 * ([moodDay]) cae en los últimos [LOW_MOOD_WINDOW_DAYS] días, hoy incluido.
 */
fun isLowMoodSustained(reviews: Collection<MorningReview>, today: LocalDate): Boolean {
    val from = today.minus(LOW_MOOD_WINDOW_DAYS - 1, DateTimeUnit.DAY)
    return reviews.count { isLowMood(it.mood) && moodDay(it) in from..today } >= LOW_MOOD_SUSTAINED_COUNT
}

/** `ENTENDIDO` en la tarjeta de ánimo bajo de [profileId] la semana que empieza el lunes [weekStart]. */
data class LowMoodDismissal(val profileId: String, val weekStart: LocalDate)

/**
 * Si Hoy muestra la tarjeta de ánimo bajo sostenido a [profileId]: con [isLowMoodSustained] y una vez
 * por semana (lunes a domingo). [dismissed] son **todas** las semanas en que se tocó `ENTENDIDO`, no
 * solo la última: si el reloj vuelve a una semana ya descartada (cambio de zona horaria), no reaparece.
 */
fun showsLowMoodCard(
    reviews: Collection<MorningReview>,
    today: LocalDate,
    profileId: String,
    dismissed: Collection<LowMoodDismissal>,
): Boolean = LowMoodDismissal(profileId, weekStart(today)) !in dismissed && isLowMoodSustained(reviews, today)

/**
 * El hábito por el que empezar en modo sereno (D-037): de los que tocan en [date], no están quitados de
 * hoy y siguen pendientes ([isPendingCommitment]), el de menos minutos ese día (con su plan, D-028);
 * a igualdad, el primero en el orden del usuario. `null` si no queda ninguno. Hoy lo pone primero con
 * `▸ empieza aquí` y el aviso de la noche sereno lo nombra. No cambia ninguna regla.
 */
fun sereneStartHabit(
    habits: Collection<HabitWithSchedules>,
    logs: Collection<HabitLog>,
    plans: Collection<DayPlan>,
    date: LocalDate,
): HabitWithSchedules? {
    val dayPlans = plans.filter { it.localDate == date }.associateBy { it.habitId }
    return dueOn(habits, date)
        .filter { !isSkipped(dayPlans[it.habit.id]) && isPendingCommitment(it, logs, date) }
        .minByOrNull { effectiveMinutes(it.habit, dayPlans[it.habit.id]) }
}
