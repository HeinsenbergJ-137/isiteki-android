package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Task
import com.isiteki.app.domain.rules.TaskError
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Contrato de datos de las tareas sueltas (D-041). Cada escritura es una operación de negocio
// atómica que revalida las reglas (`TaskRules`) con el hoy vigente. Son las mismas operaciones que
// ofrecerá el servidor MCP: capturar, clarificar (programar), completar y borrar.

sealed interface TaskResult {
    /** Escrito. [task] es la tarea tal como quedó. */
    data class Ok(val task: Task) : TaskResult
    data object NoProfile : TaskResult

    /** Esa tarea no existe (o ya se borró). */
    data object NotFound : TaskResult

    /** No se escribió nada. */
    data class Invalid(val errors: Set<TaskError>) : TaskResult

    /** La tarea ya estaba como se pide (segundo toque de `HECHO`): no se escribió nada. */
    data class Unchanged(val task: Task) : TaskResult

    /** Ya no se puede: desmarcar una tarea de otro día, editar una hecha o aplazar sin hora posible. */
    data object Locked : TaskResult

    /**
     * La tarea ya no está programada como cree quien escribe (un botón de un aviso antiguo, o una hoja
     * abierta mientras otro la movía): no se escribió nada.
     */
    data object Stale : TaskResult
}

/** Día y hora de una tarea tal como los vio quien va a escribir: la escritura los compara con la fila. */
data class TaskSchedule(val date: LocalDate?, val time: LocalTime?)

interface TaskRepository {
    /** Tareas vivas del perfil (abiertas y hechas), de la más antigua a la más reciente. */
    fun observeTasks(): Flow<List<Task>>

    /** Captura una tarea. Sin [dueDate] va al inbox. */
    suspend fun add(title: String, dueDate: LocalDate? = null, dueTime: LocalTime? = null): TaskResult

    /**
     * Cambia título, fecha y hora de una tarea abierta. [dueDate] `null` la devuelve al inbox.
     *
     * @param seen la programación que tenía al abrir la hoja. Si la fila ya es otra (p. ej. `+10 MIN`
     * desde el aviso) y la hoja no tocó el día ni la hora, se conserva la de la fila; si también los
     * cambió, [TaskResult.Stale].
     * @param title el nuevo título; `null` deja el de la fila (lo que no se tocó no pisa un cambio de otro).
     * @param alarm cómo suena su aviso (D-042); `null` lo deja como está. Sin hora se guarda `false`.
     */
    suspend fun update(
        id: String,
        title: String?,
        dueDate: LocalDate?,
        dueTime: LocalTime?,
        seen: TaskSchedule? = null,
        alarm: Boolean? = null,
    ): TaskResult

    /** Completa la tarea hoy, o la desmarca si se completó hoy (`canReopen`). */
    suspend fun setDone(id: String, done: Boolean): TaskResult

    /**
     * `HECHO` del aviso [announced]: completa la tarea solo si sigue programada como decía el aviso
     * ([TaskResult.Stale] si se movió o volvió al inbox). Ya hecha: [TaskResult.Unchanged].
     */
    suspend fun completeFromReminder(id: String, announced: TaskSchedule): TaskResult

    /**
     * `+10 MIN` del aviso [announced]: mueve solo la hora (`taskSnoozedTime`) si la tarea sigue
     * programada como decía el aviso; un segundo toque o un aviso antiguo, [TaskResult.Stale]. [now]
     * (la hora local) se lee dentro de la transacción. Sin hora posible hoy, [TaskResult.Locked].
     */
    suspend fun snooze(id: String, announced: TaskSchedule, now: () -> LocalTime): TaskResult

    /** Borra la tarea (tombstone, nunca `DELETE`). */
    suspend fun delete(id: String): TaskResult
}
