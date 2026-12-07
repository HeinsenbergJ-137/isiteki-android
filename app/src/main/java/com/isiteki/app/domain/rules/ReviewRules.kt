package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// Ventana de edición de 2 días calendario y revisión matutina (D-003, D-004).
// "Hoy" siempre es el día local del dispositivo y lo da quien llama: aquí no hay reloj.

fun LocalDate.previousDay(): LocalDate = minus(1, DateTimeUnit.DAY)
fun LocalDate.nextDay(): LocalDate = plus(1, DateTimeUnit.DAY)

/** El día D se puede editar durante D y D+1 (hora local). A las 00:00 de D+2 queda cerrado. */
fun isWithinEditWindow(date: LocalDate, today: LocalDate): Boolean =
    date == today || date == today.previousDay()

/**
 * Si [date] sigue abierto: hoy siempre; ayer mientras su revisión no esté confirmada.
 * Un día abierto sin registros es "pendiente", no "fallado".
 */
fun isDayOpen(date: LocalDate, today: LocalDate, reviewedDates: Set<LocalDate>): Boolean =
    date == today || (date == today.previousDay() && date !in reviewedDates)

/** Resultado de comprobar si se puede registrar (o desmarcar) un hábito en un día. */
enum class LogCheck {
    OK,

    /** El día aún no ha llegado. */
    FUTURE,

    /** Fuera de la ventana de 2 días calendario. */
    OUT_OF_WINDOW,

    /** Ayer, pero su revisión matutina ya se confirmó: el día está cerrado. */
    DAY_CLOSED_BY_REVIEW,

    /** El hábito no estaba programado ese día (incluye antes del alta y desde el archivo). */
    NOT_SCHEDULED,
}

/**
 * Comprueba si se puede marcar o desmarcar [item] en [date], visto desde [today].
 * Un hábito archivado hoy aún se puede registrar ayer si estaba programado y la revisión sigue abierta.
 */
fun checkLog(
    item: HabitWithSchedules,
    date: LocalDate,
    today: LocalDate,
    reviewedDates: Set<LocalDate>,
): LogCheck = when {
    date > today -> LogCheck.FUTURE
    !isWithinEditWindow(date, today) -> LogCheck.OUT_OF_WINDOW
    !isDayOpen(date, today, reviewedDates) -> LogCheck.DAY_CLOSED_BY_REVIEW
    !isScheduled(item, date) -> LogCheck.NOT_SCHEDULED
    else -> LogCheck.OK
}

enum class ReviewAvailability {
    AVAILABLE,

    /** La revisión de ese día ya se confirmó. */
    ALREADY_DONE,

    /** Se abrió a tiempo, pero la ventana de 2 días ya se cerró (p. ej., abierta el lunes y guardada el martes). */
    EXPIRED,

    /** No hay nada que revisar: el día es anterior al alta del perfil, o es hoy o futuro. */
    NOT_APPLICABLE,
}

/**
 * Si se puede revisar [target] visto desde [today]. [target] se fija al abrir la revisión
 * (siempre "ayer" en ese momento) y se revalida al guardar, dentro de la transacción.
 */
fun reviewAvailability(
    target: LocalDate,
    today: LocalDate,
    profileStart: LocalDate,
    alreadyReviewed: Boolean,
): ReviewAvailability = when {
    target >= today -> ReviewAvailability.NOT_APPLICABLE
    target < profileStart -> ReviewAvailability.NOT_APPLICABLE
    alreadyReviewed -> ReviewAvailability.ALREADY_DONE
    !isWithinEditWindow(target, today) -> ReviewAvailability.EXPIRED
    else -> ReviewAvailability.AVAILABLE
}

/** Máximo de caracteres del momento memorable (1 línea). */
const val MEMORABLE_MOMENT_MAX = 80

/** Horas de sueño admitidas: de 0 a 16, en pasos de media hora. */
const val SLEEP_HOURS_MAX = 16f

/** Momento memorable en 1 línea: sin saltos de línea, recortado y `null` si queda vacío. */
fun normalizeMoment(text: String?): String? =
    text?.replace(Regex("\\s+"), " ")?.trim()?.take(MEMORABLE_MOMENT_MAX)?.ifEmpty { null }

/** Horas de sueño redondeadas a la media hora y acotadas a [0, 16]; `null` si no se indican. */
fun normalizeSleepHours(hours: Float?): Float? =
    hours?.coerceIn(0f, SLEEP_HOURS_MAX)?.let { Math.round(it * 2) / 2f }

/**
 * Horas de sueño por día en que uno se despierta: la revisión del día D guarda la noche
 * de D a D+1, que se dibuja en D+1 (así se alinea con el día al que afecta).
 */
fun sleepByWakeDate(reviews: Collection<MorningReview>): Map<LocalDate, Float> =
    reviews.mapNotNull { r -> r.sleepHours?.let { r.reviewedDate.nextDay() to it } }.toMap()

/** Cambios que hay que aplicar a los registros de un día para dejarlo como pide la revisión. */
data class ReviewChanges(
    val toAdd: Set<String>,
    val toRemove: Set<String>,
)

/**
 * Diferencia entre los hábitos registrados ([currentlyDone]) y los que el usuario deja marcados
 * en la revisión ([desiredDone]). Solo se aceptan hábitos programados ese día: el resto se ignora.
 */
fun planReviewChanges(
    scheduledHabitIds: Set<String>,
    currentlyDone: Set<String>,
    desiredDone: Set<String>,
): ReviewChanges {
    val desired = desiredDone intersect scheduledHabitIds
    val current = currentlyDone intersect scheduledHabitIds
    return ReviewChanges(toAdd = desired - current, toRemove = current - desired)
}
