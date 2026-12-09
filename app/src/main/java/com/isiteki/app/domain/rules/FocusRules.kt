package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.LocalDate

// Temporizador de enfoque (D-032). Funciones puras: el ahora (epoch ms del reloj de pared real, sin
// fecha simulada) y el hoy los da quien llama. Se cuenta el reloj de pared, no el tiempo de proceso:
// si Android cierra la app, al volver la sesión sigue donde debe. La fecha simulada (D-019) solo
// decide [FocusSession.date], el día del registro. El temporizador nunca registra nada solo: `HECHO` usa la
// ruta de siempre (`checkLog` y minutos efectivos congelados, D-015), y las horas siguen siendo los
// minutos del hábito, no los minutos reales del temporizador.

/** Minutos que se añaden con `+5 MIN` cuando se cumple el tiempo. */
const val FOCUS_EXTEND_MINUTES = 5

/** Minutos de una sesión con `Enfoque de 1 minuto` (solo DEPURACIÓN, debug). */
const val FOCUS_DEBUG_MINUTES = 1

private const val MINUTE_MS = 60_000L

/**
 * Sesión de enfoque en curso (D-032). Solo hay una a la vez.
 *
 * @property date día al que pertenece: se registra en él aunque la sesión cruce la medianoche,
 *   mientras su ventana siga abierta (D-016, `checkLog`).
 * @property plannedMinutes minutos de la cuenta atrás: los efectivos del día al empezar (D-028).
 * @property startedAtMillis inicio, en epoch ms del reloj de pared real (nunca el simulado).
 * @property pausedAtMillis inicio de la pausa en curso; `null` si corre.
 * @property pausedTotalMillis suma de las pausas ya terminadas.
 * @property id identificador de esta sesión (UUID al empezar): distingue una sesión nueva del mismo
 *   hábito de la anterior.
 * @property revision sube en cada transición ([applyFocusCommand]): los eventos de una versión
 *   anterior caducan.
 * @property liveUpdateDismissed el usuario quitó la actualización en vivo de esta sesión: se vuelve a
 *   publicar como notificación fija normal, sin pedir otra vez la promoción.
 */
data class FocusSession(
    val habitId: String,
    val date: LocalDate,
    val plannedMinutes: Int,
    val startedAtMillis: Long,
    val pausedAtMillis: Long? = null,
    val pausedTotalMillis: Long = 0,
    val id: String = "",
    val revision: Int = 0,
    val liveUpdateDismissed: Boolean = false,
) {
    init {
        require(plannedMinutes > 0) { "Una sesión dura al menos 1 minuto" }
        require(pausedTotalMillis >= 0) { "Las pausas no pueden restar tiempo" }
        require(revision >= 0) { "La revisión empieza en 0" }
    }

    val isPaused: Boolean get() = pausedAtMillis != null

    /** Esta versión de la sesión: la llevan los botones de la notificación y la alarma. */
    val ref: FocusRef get() = FocusRef(id, revision)

    private val plannedMillis: Long get() = plannedMinutes * MINUTE_MS

    /**
     * Tiempo de enfoque ya corrido en [now], sin las pausas y entre 0 y los minutos previstos. Si el
     * reloj retrocede por debajo del inicio, 0.
     */
    fun elapsed(now: Long): Long {
        val until = pausedAtMillis ?: now
        return (until - startedAtMillis - pausedTotalMillis).coerceIn(0, plannedMillis)
    }

    /**
     * Milisegundos que faltan en [now] (0 si ya se cumplió). En pausa no bajan. Salen del mismo plazo
     * que [endsAt]: si el reloj retrocede, quedan más que los previstos, como dicen la notificación y
     * la alarma.
     */
    fun remaining(now: Long): Long = (startedAtMillis + pausedTotalMillis + plannedMillis - (pausedAtMillis ?: now)).coerceAtLeast(0)

    /**
     * Instante (epoch ms) en que termina, visto en [now]: corriendo, inicio + pausas + previstos; en
     * pausa, [now] + lo que falta (cada segundo de pausa lo retrasa).
     */
    fun endsAt(now: Long): Long = if (isPaused) now + remaining(now) else startedAtMillis + pausedTotalMillis + plannedMillis

    /** Si el tiempo ya se cumplió en [now] (exactamente en [endsAt] ya cuenta). */
    fun isFinished(now: Long): Boolean = remaining(now) == 0L

    /** Fracción cumplida en [now], de 0 a 1 (la barra de la pantalla de enfoque). */
    fun progress(now: Long): Float = elapsed(now).toFloat() / plannedMillis

    /** Minutos enteros ya corridos en [now] (`Llevas 18 min.` al terminar antes de tiempo). */
    fun elapsedMinutes(now: Long): Int = (elapsed(now) / MINUTE_MS).toInt()

    /** Pausa en [now]. Si ya está en pausa o el tiempo se cumplió, no cambia. */
    fun pause(now: Long): FocusSession = if (isPaused || isFinished(now)) this else copy(pausedAtMillis = now)

    /** Sigue en [now]: la pausa pasa a [pausedTotalMillis]. Si no estaba en pausa, no cambia. */
    fun resume(now: Long): FocusSession {
        val pausedAt = pausedAtMillis ?: return this
        return copy(pausedAtMillis = null, pausedTotalMillis = pausedTotalMillis + (now - pausedAt).coerceAtLeast(0))
    }

    /**
     * `+5 MIN` en [now]: quedan [minutes] más que ahora. Si el tiempo ya se cumplió, cuentan desde
     * [now] (el rato pasado desde el final no se come los minutos nuevos).
     */
    fun extend(now: Long, minutes: Int = FOCUS_EXTEND_MINUTES): FocusSession {
        require(minutes > 0) { "Solo se alarga" }
        val overrun = if (isFinished(now) && !isPaused) (now - endsAt(now)).coerceAtLeast(0) else 0
        return copy(plannedMinutes = plannedMinutes + minutes, pausedTotalMillis = pausedTotalMillis + overrun)
    }
}

/** Resultado de comprobar si se puede empezar un enfoque. */
enum class FocusCheck {
    OK,

    /** Ya hay una sesión (de este u otro hábito): se termina antes. */
    BUSY,

    /** El hábito ya está registrado ese día. */
    LOGGED,

    /** El hábito no toca ese día (ni días fijos ni semanal activo), o no existe. */
    NOT_DUE,

    /** Solo se empieza hoy: nunca para ayer ni para mañana. */
    NOT_TODAY,
}

/**
 * Si se puede empezar un enfoque de [item] en [date] visto desde [today] (D-032): solo hoy, si el
 * hábito toca hoy y aún no está registrado, y si no hay otra sesión ([current]).
 */
fun checkFocusStart(
    item: HabitWithSchedules?,
    date: LocalDate,
    today: LocalDate,
    logs: Collection<HabitLog>,
    current: FocusSession?,
): FocusCheck = when {
    current != null -> FocusCheck.BUSY
    date != today -> FocusCheck.NOT_TODAY
    item == null || !isDueOn(item, date) -> FocusCheck.NOT_DUE
    logs.any { it.habitId == item.habit.id && it.localDate == date } -> FocusCheck.LOGGED
    else -> FocusCheck.OK
}

/**
 * Minutos de la cuenta atrás de [item] en [date] con su [plan] del día: los efectivos (D-028, con
 * los valores vigentes ese día, D-031), o [FOCUS_DEBUG_MINUTES] con `Enfoque de 1 minuto`.
 */
fun focusMinutes(item: HabitWithSchedules, plan: DayPlan?, date: LocalDate, oneMinute: Boolean): Int =
    if (oneMinute) FOCUS_DEBUG_MINUTES else effectiveMinutes(habitOn(item.habit, date), plan)

/**
 * Sesión [id] nueva de [item] en [date] que empieza en [now] (reloj real, [focusMinutes]), en la
 * revisión 0. Comprobar antes con [checkFocusStart].
 */
fun newFocusSession(item: HabitWithSchedules, plan: DayPlan?, date: LocalDate, now: Long, oneMinute: Boolean, id: String): FocusSession =
    FocusSession(
        habitId = item.habit.id,
        date = date,
        plannedMinutes = focusMinutes(item, plan, date, oneMinute),
        startedAtMillis = now,
        id = id,
    )

/**
 * Si `HECHO` puede registrar [session] visto desde [today] (D-016): el registro va al día de la
 * sesión, aunque haya cruzado la medianoche, mientras su ventana siga abierta. Es el mismo
 * `checkLog` que revalida el repositorio al escribir.
 */
fun checkFocusLog(item: HabitWithSchedules, session: FocusSession, today: LocalDate, reviewedDates: Set<LocalDate>): LogCheck =
    checkLog(item, session.date, today, reviewedDates)
