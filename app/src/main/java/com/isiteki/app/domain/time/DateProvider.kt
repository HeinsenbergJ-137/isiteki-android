package com.isiteki.app.domain.time

import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Día y hora local del dispositivo. Inyectable con un reloj falso en los tests. */
interface DateProvider {
    /** Hoy; se actualiza al cruzar la medianoche y al volver a primer plano. */
    val today: StateFlow<LocalDate>

    /** Hoy, leído del reloj en este instante (para revalidar dentro de una transacción). */
    fun currentDate(): LocalDate

    /**
     * Hora local (horas y minutos) para pintar lo que depende de la hora del día, p. ej.
     * `Planifica mañana ›` desde la hora de la noche. Se refresca como [today].
     */
    val timeOfDay: StateFlow<LocalTime>

    /**
     * Epoch ms UTC, para auditoría (`created_at` / `updated_at`) y para calcular los avisos (D-029).
     * Con fecha simulada se desplaza igual que [currentDate].
     */
    fun nowMillis(): Long

    /**
     * Epoch ms del reloj real, sin fecha simulada (D-019): el enfoque (D-032) guarda su inicio y sus
     * pausas en este reloj, así que cambiar la fecha simulada no consume ni alarga una sesión. Sin
     * fecha simulada coincide con [nowMillis].
     */
    fun realNowMillis(): Long = nowMillis()
}
