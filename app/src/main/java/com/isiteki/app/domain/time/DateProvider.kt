package com.isiteki.app.domain.time

import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate

/** Día local del dispositivo. Inyectable con un reloj falso en los tests. */
interface DateProvider {
    /** Hoy; se actualiza al cruzar la medianoche y al volver a primer plano. */
    val today: StateFlow<LocalDate>

    /** Hoy, leído del reloj en este instante (para revalidar dentro de una transacción). */
    fun currentDate(): LocalDate

    /** Epoch ms UTC, solo para auditoría (`created_at` / `updated_at`). */
    fun nowMillis(): Long
}
