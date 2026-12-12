package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.LocalDate

// Tamaño de la celebración al marcar un hábito (D-030) y celebración grande de los hitos (D-034). Puro:
// la pantalla, el sonido y la vibración solo lo ejecutan.

/** Sonidos propios de la app (`res/raw`). */
enum class CelebrationSound {
    /** `marca`: cada hábito marcado a tiempo. */
    MARK,

    /** `dia_cuenta`: el primer hábito del día. */
    DAY_COUNTS,

    /** `dia_completo`: todos los hábitos de días fijos de hoy cumplidos. */
    FULL_DAY,

    /** `hito` (1,5 s): la celebración grande de un hito (D-034). */
    MILESTONE,
}

/**
 * Lo que hace la app al marcar un hábito.
 *
 * @property late marcado tarde (pestaña AYER, D-022): `Tarde, pero cuenta.`, sin vibración ni sonido.
 * @property dayCounts primer registro del día: «DÍA QUE CUENTA».
 * @property fullDay completa el día: franja de brillo en la racha y `Día completo. +…` (una vez por día).
 * @property sound el sonido del tamaño mayor, o `null` (tarde, sonidos apagados o móvil en silencio).
 */
data class Celebration(
    val late: Boolean,
    val dayCounts: Boolean,
    val fullDay: Boolean,
    val sound: CelebrationSound?,
) {
    /** Solo lo marcado a tiempo vibra. */
    val vibrate: Boolean get() = !late
}

/**
 * Si una marca es tardía: viene de la pestaña AYER o su día ya pasó. La pestaña manda aunque un
 * cambio de zona devuelva el reloj a ese día.
 */
fun isLateMark(date: LocalDate, today: LocalDate, fromYesterdayTab: Boolean): Boolean = fromYesterdayTab || date < today

/** Si el registro recién escrito en [date] es el único de ese día (el que hace que el día cuente). */
fun isFirstOfDay(logs: Collection<HabitLog>, date: LocalDate): Boolean = logs.count { it.localDate == date } == 1

/**
 * Tamaño de la celebración de una marca (nunca de un desmarque).
 *
 * @param firstOfDay es el primer registro del día y aún no se celebró.
 * @param completesDay deja el día completo ([DayCompletion.isFull]) y aún no se celebró. Los quitados
 * de hoy siguen exigidos (D-028): el día solo se completa si también están hechos.
 * @param soundOn `Sonidos` activado y el móvil no está en silencio ni en vibración.
 */
fun celebrationFor(late: Boolean, firstOfDay: Boolean, completesDay: Boolean, soundOn: Boolean): Celebration {
    if (late) return Celebration(late = true, dayCounts = false, fullDay = false, sound = null)
    val sound = when {
        !soundOn -> null
        completesDay -> CelebrationSound.FULL_DAY
        firstOfDay -> CelebrationSound.DAY_COUNTS
        else -> CelebrationSound.MARK
    }
    return Celebration(late = false, dayCounts = firstOfDay, fullDay = completesDay, sound = sound)
}

/**
 * Línea de la ventana de sistema tras marcar: `Día completo. +3 h 45 min.` si completa el día; si
 * no, la evidencia del hábito ([evidenceLine]). Lo marcado tarde no la lleva (recompensa menor).
 */
fun celebrationLine(c: Celebration, item: HabitWithSchedules?, logs: Collection<HabitLog>, date: LocalDate): String? = when {
    c.fullDay -> fullDayMessage(minutesOn(logs, date))
    c.late || item == null -> null
    else -> evidenceLine(item, logs, date)
}

/**
 * Vibración de la celebración grande (D-034): 3 pulsos, en ms, alternando vibración y pausa: 40 ms,
 * pausa 60, 40 ms, pausa 60 y 120 ms. Para `VibrationEffect.createWaveform`, que empieza por una
 * espera, se antepone un 0.
 */
val MILESTONE_VIBRATION_MS: List<Long> = listOf(40, 60, 40, 60, 120)

/**
 * Sonido de la celebración grande: `hito`, con las reglas de silencio de D-030 (ni con `Sonidos`
 * apagado ni con el móvil en silencio o en vibración, [soundOn]). La vibración va siempre: el hito es
 * real aunque el registro que lo cruzó fuera tardío o llegara desde una notificación.
 */
fun milestoneSound(soundOn: Boolean): CelebrationSound? = if (soundOn) CelebrationSound.MILESTONE else null

/**
 * Sonido al completar una tarea (D-041): el mismo `marca` de un hábito, con las reglas de silencio de
 * D-030 ([soundOn]). Nunca los sonidos de día (`dia_cuenta`, `dia_completo`): una tarea no hace que el
 * día cuente. Desmarcar no suena.
 */
fun taskDoneSound(soundOn: Boolean): CelebrationSound? = if (soundOn) CelebrationSound.MARK else null
