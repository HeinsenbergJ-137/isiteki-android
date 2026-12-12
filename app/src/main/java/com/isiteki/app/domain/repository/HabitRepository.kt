package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitDraftError
import kotlinx.coroutines.flow.Flow

// Contrato de datos. La UI y los ViewModels dependen de esta interfaz, nunca de Room.
// Las escrituras revalidan las reglas de dominio con el "hoy" vigente en el momento de
// escribir y devuelven un resultado tipado: no lanzan excepciones de negocio.

sealed interface HabitWriteResult {
    data object Ok : HabitWriteResult
    data object UnknownHabit : HabitWriteResult
    data object AlreadyArchived : HabitWriteResult
    data object NoProfile : HabitWriteResult
    data class Invalid(val errors: Set<HabitDraftError>) : HabitWriteResult
}

interface HabitRepository {
    /** Todos los hábitos, archivados incluidos (hacen falta para el historial y la racha). */
    fun observeHabits(): Flow<List<HabitWithSchedules>>

    /**
     * Archiva desde hoy. Los días anteriores conservan historia y horas. Si una revisión ya cerró hoy
     * o un día posterior (reloj que retrocede), desde el día siguiente al cierre (D-003). Un archivo
     * futuro (`FUERA` de «Prepara el mes») aún no vale: archivar lo adelanta (D-031).
     */
    suspend fun archive(habitId: String): HabitWriteResult

    /** Nueva versión de programación desde hoy (D-002), con el mismo límite de cierre que [archive]. */
    suspend fun reschedule(habitId: String, cadence: Cadence): HabitWriteResult

    /** Crea un hábito desde hoy, al final del orden del usuario. */
    suspend fun create(draft: HabitDraft): HabitWriteResult

    /**
     * Guarda la hoja de edición. Solo cambian los campos editados (`habitAfterEdit`): los registros ya
     * hechos conservan sus minutos y su área congelados, y un campo que estaba pendiente para el día
     * 1 lo pierde (gana la edición más reciente, D-031). Si cambia la cadencia, se crea una versión
     * nueva como en [reschedule], nunca antes del alta; el pasado no cambia.
     */
    suspend fun update(habitId: String, draft: HabitDraft): HabitWriteResult

    /**
     * Nuevo orden del usuario: [habitIds] de arriba abajo (los que no estén conservan su orden
     * detrás). Solo cambia el orden de la lista, nunca la historia.
     */
    suspend fun reorder(habitIds: List<String>): HabitWriteResult

    /**
     * Cómo suena el aviso del hábito (D-042): [alarm] `true` = `ALARMA`. Vale desde ya, sin tocar la
     * historia. Archivado: [HabitWriteResult.AlreadyArchived].
     */
    suspend fun setAlarm(habitId: String, alarm: Boolean): HabitWriteResult
}
