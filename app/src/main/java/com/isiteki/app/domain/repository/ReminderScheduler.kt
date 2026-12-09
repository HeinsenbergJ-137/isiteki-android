package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.Reminder
import kotlin.time.Instant

// Contrato del sistema de alarmas (D-029). La implementación con AlarmManager vive en
// `data/reminders`; qué avisos hay lo decide `ReminderRules` y quién los programa,
// `domain/usecase/RescheduleReminders`.

interface ReminderScheduler {
    /** Si el sistema deja programar alarmas exactas («Avisos puntuales»). Si no, suenan en una ventana de 10 min. */
    fun canScheduleExact(): Boolean

    /**
     * Ids de los avisos programados ahora mismo, de cualquier modo de datos (D-019): se guardan aparte
     * de los datos de cada modo para poder cancelarlos al cambiar de modo.
     */
    suspend fun scheduledIds(): Set<String>

    /** Recuerda [ids] como los avisos programados. */
    suspend fun saveScheduledIds(ids: Set<String>)

    /** Programa (o reprograma, mismo id) [reminder] para que suene en [at], ya en el reloj real. */
    fun schedule(reminder: Reminder, at: Instant)

    /** Cancela la alarma del aviso [id], si existe. */
    fun cancel(id: String)

    /** Despertador sin notificación que vuelve a calcular los avisos en [at] (la ventana de 36 h avanza). */
    fun scheduleRefresh(at: Instant)
}
