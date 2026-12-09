package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import java.text.BreakIterator
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toKotlinLocalDate

// Ventana de edición de 2 días calendario y revisión matutina (D-003, D-004).
// "Hoy" siempre es el día local del dispositivo y lo da quien llama: aquí no hay reloj.

fun LocalDate.previousDay(): LocalDate = minus(1, DateTimeUnit.DAY)
fun LocalDate.nextDay(): LocalDate = plus(1, DateTimeUnit.DAY)

/** El día D se puede editar durante D y D+1 (hora local). A las 00:00 de D+2 queda cerrado. */
fun isWithinEditWindow(date: LocalDate, today: LocalDate): Boolean =
    date == today || date == today.previousDay()

/**
 * Si [date] sigue abierto: hoy o ayer, salvo que su revisión ya se haya confirmado. El cierre
 * persistido manda siempre: si un cambio de zona horaria devuelve el reloj a un día ya revisado,
 * ese día sigue cerrado. Un día abierto sin registros es "pendiente", no "fallado".
 */
fun isDayOpen(date: LocalDate, today: LocalDate, reviewedDates: Set<LocalDate>): Boolean =
    date !in reviewedDates && isWithinEditWindow(date, today)

/**
 * Si [log] se marcó tarde: se creó (`created_at`) en un día local, según [zone], posterior a su día
 * ([HabitLog.localDate]). Un registro sin `created_at` conocido no se considera tarde. Aún no se
 * muestra; servirá para que el compañero vea «marcado al día siguiente» (Fase 9).
 */
fun isLateLog(log: HabitLog, zone: TimeZone): Boolean {
    val created = log.createdAtMillis ?: return false
    val createdOn = java.time.Instant.ofEpochMilli(created).atZone(java.time.ZoneId.of(zone.id)).toLocalDate().toKotlinLocalDate()
    return createdOn > log.localDate
}

/** Resultado de comprobar si se puede registrar (o desmarcar) un hábito en un día. */
enum class LogCheck {
    OK,

    /** El día aún no ha llegado. */
    FUTURE,

    /** Fuera de la ventana de 2 días calendario. */
    OUT_OF_WINDOW,

    /** Ayer, pero su revisión matutina ya se confirmó: el día está cerrado. */
    DAY_CLOSED_BY_REVIEW,

    /**
     * El hábito no tocaba ese día: ni programado en días fijos ni activo como «N veces por semana»
     * (incluye antes del alta y desde el archivo).
     */
    NOT_SCHEDULED,
}

/**
 * Comprueba si se puede marcar o desmarcar [item] en [date], visto desde [today]: hoy o ayer si
 * sigue abierto (D-016), y solo si el hábito tocaba ese día (días fijos o semanal activo). Un
 * hábito archivado hoy aún se puede registrar ayer si tocaba y la revisión sigue abierta.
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
    !isScheduled(item, date) && !isWeeklyOn(item, date) -> LogCheck.NOT_SCHEDULED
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

/** Máximo de caracteres visibles (grafemas) de «lo mejor del día» (1 línea, D-031). */
const val BEST_OF_DAY_MAX = 80

/** Horas de sueño admitidas: de 0 a 16, en pasos de media hora. */
const val SLEEP_HOURS_MAX = 16f

/**
 * Primeros [max] grafemas de [text] (lo que el usuario ve como un carácter): nunca parte un emoji,
 * un par sustituto ni una letra de su acento combinado.
 */
fun takeGraphemes(text: String, max: Int): String {
    require(max >= 0) { "El máximo no puede ser negativo" }
    val boundaries = BreakIterator.getCharacterInstance().apply { setText(text) }
    var end = 0
    repeat(max) {
        val next = boundaries.next()
        if (next == BreakIterator.DONE) return text
        end = next
    }
    return text.substring(0, end)
}

/**
 * «Lo mejor del día» mientras se escribe: 1 línea (los saltos pasan a espacio) y como mucho
 * [BEST_OF_DAY_MAX] grafemas. No recorta espacios, para no impedir escribir la palabra siguiente;
 * eso lo hace [normalizeBestOfDay] al guardar.
 */
fun limitBestOfDay(text: String): String = takeGraphemes(text.replace(Regex("[\\r\\n]"), " "), BEST_OF_DAY_MAX)

/**
 * «Lo mejor del día» al guardar: espacios colapsados, como mucho [BEST_OF_DAY_MAX] grafemas
 * (sin partir emojis), recortado **después** de cortar para que nunca acabe en espacio, y `null`
 * si queda vacío.
 */
fun normalizeBestOfDay(text: String?): String? {
    if (text == null) return null
    val oneLine = text.replace(Regex("\\s+"), " ").trimStart()
    return takeGraphemes(oneLine, BEST_OF_DAY_MAX).trim().ifEmpty { null }
}

/** Horas de sueño redondeadas a la media hora y acotadas a [0, 16]; `null` si no se indican. */
fun normalizeSleepHours(hours: Float?): Float? =
    hours?.coerceIn(0f, SLEEP_HOURS_MAX)?.let { Math.round(it * 2) / 2f }

/**
 * Horas de sueño por día en que uno se despierta: la revisión del día D guarda la noche
 * de D a D+1, que se dibuja en D+1 (así se alinea con el día al que afecta).
 */
fun sleepByWakeDate(reviews: Collection<MorningReview>): Map<LocalDate, Float> =
    reviews.mapNotNull { r -> r.sleepHours?.let { r.reviewedDate.nextDay() to it } }.toMap()

/** Correcciones explícitas que el usuario hizo en la revisión. */
data class ReviewChanges(
    val toAdd: Set<String>,
    val toRemove: Set<String>,
)

/**
 * Correcciones respecto al estado que el usuario **vio** al abrir la revisión ([initiallyDone]),
 * no respecto al estado actual de la base de datos: así una marca que llegue después de cargar
 * el formulario (y que el usuario no tocó) nunca se borra.
 */
fun reviewCorrections(initiallyDone: Set<String>, desiredDone: Set<String>): ReviewChanges =
    ReviewChanges(toAdd = desiredDone - initiallyDone, toRemove = initiallyDone - desiredDone)

/**
 * Qué muestra la revisión de un día.
 *
 * @property habits hábitos que aparecen, en el orden de la pantalla Hoy.
 * @property done ids de [habits] con registro activo ese día: lo que el usuario **ve** al abrir y
 * la base de [reviewCorrections].
 */
data class ReviewItems(
    val habits: List<HabitWithSchedules>,
    val done: Set<String>,
)

/**
 * Hábitos que aparecen en la revisión de [target]: los programados ese día, los semanales activos
 * y cualquiera con un registro activo ese día, aunque después se archivara o se reprogramara. Así
 * un registro que cuenta tiempo nunca desaparece del editor y se puede retirar (D-002, D-007).
 *
 * @param logs registros activos (de cualquier día: solo se usan los de [target]).
 */
fun reviewItems(
    habits: Collection<HabitWithSchedules>,
    logs: Collection<HabitLog>,
    target: LocalDate,
): ReviewItems {
    val loggedIds = logs.filter { it.localDate == target }.map { it.habitId }.toSet()
    val shown = habits
        .filter { isScheduled(it, target) || isWeeklyOn(it, target) || it.habit.id in loggedIds }
        .map { it.on(target) } // con sus valores de ese día (D-031)
        .sortedWith(habitOrder)
    return ReviewItems(habits = shown, done = loggedIds intersect shown.map { it.habit.id }.toSet())
}

/** Escrituras que aplica la confirmación de una revisión, ya filtradas por las reglas. */
data class ReviewWrites(
    val toAdd: List<HabitWithSchedules>,
    val toRemove: List<HabitWithSchedules>,
)

/**
 * Qué correcciones de [changes] se aplican al confirmar la revisión de [target] visto desde [today].
 *
 * - **Altas**: solo hábitos conocidos que [checkLog] acepta ese día (ventana de 2 días y
 *   programación; la revisión aún no está confirmada, así que el día cuenta como abierto).
 * - **Bajas**: cualquier hábito conocido con registro activo ese día ([activeLogIds]), aunque se
 *   archivara después: el usuario lo vio en la revisión y puede retirarlo. La ventana la valida
 *   antes [reviewAvailability].
 *
 * Los ids desconocidos se ignoran. Nunca se escribe nada que no sea una corrección explícita (D-003).
 */
fun planReviewWrites(
    changes: ReviewChanges,
    habits: Collection<HabitWithSchedules>,
    activeLogIds: Set<String>,
    target: LocalDate,
    today: LocalDate,
): ReviewWrites {
    val byId = habits.associateBy { it.habit.id }
    return ReviewWrites(
        toAdd = changes.toAdd.mapNotNull { byId[it] }
            .filter { checkLog(it, target, today, reviewedDates = emptySet()) == LogCheck.OK },
        toRemove = changes.toRemove.filter { it in activeLogIds }.mapNotNull { byId[it] },
    )
}
