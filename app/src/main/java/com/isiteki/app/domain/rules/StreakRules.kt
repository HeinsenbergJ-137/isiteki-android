package com.isiteki.app.domain.rules

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

// Racha con escudo semanal y récord (D-004, se mantiene en el rediseño D-015).
// Funciones puras: sin Android ni reloj del sistema.

/** Estado de un día para la racha. */
enum class DayStatus {
    /** Al menos 1 hábito registrado. Cuenta aunque el día siga abierto. */
    DONE,

    /** Día abierto (hoy, o ayer sin revisión confirmada), programado y sin registros: ni suma ni rompe. */
    PENDING,

    /** Día cerrado, con hábitos programados y sin registros, sin escudo: rompe la racha. */
    MISSED,

    /** Día cerrado y fallado que salvó el escudo de su propia semana: ni suma ni rompe. */
    SHIELDED,

    /** Día sin hábitos programados (abierto o cerrado) y sin registros: neutro. */
    NEUTRAL,
}

/**
 * @property current racha actual en días cumplidos.
 * @property best mejor racha histórica.
 * @property shieldUsedThisWeek si el escudo de la semana de `today` ya se gastó.
 * @property statuses estado de cada día desde el primer día con registros hasta `today`.
 */
data class StreakInfo(
    val current: Int,
    val best: Int,
    val shieldUsedThisWeek: Boolean,
    val statuses: Map<LocalDate, DayStatus> = emptyMap(),
) {
    /** Día que salvó el escudo de la semana de `today`, o `null` si sigue libre. */
    val shieldUsedOn: LocalDate?
        get() = statuses.entries.lastOrNull { it.value == DayStatus.SHIELDED }
            ?.key?.takeIf { shieldUsedThisWeek && weekStart(it) == weekStart(statuses.keys.max()) }

    /** Si el escudo de la semana de `today` sigue libre (1 por semana, D-004). */
    val shieldAvailable: Boolean get() = !shieldUsedThisWeek
}

/**
 * Calcula la racha (D-004).
 *
 * - Un día cuenta si tiene **al menos 1 registro**. Los días abiertos cuentan en cuanto
 *   tienen un registro y se recalculan si se desmarca el último.
 * - Un día sin hábitos programados ([isScheduledDay] = false) y sin registros es neutro.
 * - Un día abierto ([isOpenDay]) y programado sin registros es **pendiente**: ni suma ni rompe
 *   ni gasta escudo.
 * - Un día cerrado, programado y sin registros es un fallo. Si hay racha activa y el escudo
 *   de **la semana del día fallado** (lunes a domingo) está libre, lo gasta y la racha sigue
 *   (ese día no suma). Un domingo fallado que se cierra el lunes gasta el escudo de la semana
 *   anterior, nunca el de la nueva.
 *
 * @param completionDates fechas con al menos un registro (se admiten duplicados).
 * @param isOpenDay si el día sigue abierto. Es obligatorio: ayer sigue abierto hasta que se
 *   confirma su revisión, y solo quien conoce las revisiones puede decirlo (ver [isDayOpen]).
 */
fun computeStreak(
    completionDates: Collection<LocalDate>,
    today: LocalDate,
    isScheduledDay: (LocalDate) -> Boolean = { true },
    isOpenDay: (LocalDate) -> Boolean,
): StreakInfo {
    val done = completionDates.filter { it <= today }.toSet()
    val first = done.minOrNull()
        ?: return StreakInfo(current = 0, best = 0, shieldUsedThisWeek = false)

    var current = 0
    var best = 0
    val weeksWithShieldUsed = mutableSetOf<LocalDate>()
    val statuses = linkedMapOf<LocalDate, DayStatus>()

    var day = first
    while (day <= today) {
        val status = when {
            day in done -> DayStatus.DONE
            !isScheduledDay(day) -> DayStatus.NEUTRAL
            isOpenDay(day) -> DayStatus.PENDING
            current > 0 && weekStart(day) !in weeksWithShieldUsed -> {
                weeksWithShieldUsed += weekStart(day)
                DayStatus.SHIELDED
            }
            else -> DayStatus.MISSED
        }
        when (status) {
            DayStatus.DONE -> {
                current++
                best = maxOf(best, current)
            }
            DayStatus.MISSED -> current = 0
            DayStatus.PENDING, DayStatus.SHIELDED, DayStatus.NEUTRAL -> Unit
        }
        statuses[day] = status
        day = day.plus(1, DateTimeUnit.DAY)
    }

    return StreakInfo(
        current = current,
        best = best,
        shieldUsedThisWeek = weekStart(today) in weeksWithShieldUsed,
        statuses = statuses,
    )
}

/** Lunes de la semana de [date]. */
fun weekStart(date: LocalDate): LocalDate =
    date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
