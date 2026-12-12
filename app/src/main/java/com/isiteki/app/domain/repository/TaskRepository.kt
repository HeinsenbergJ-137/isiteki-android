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
}

interface TaskRepository {
    /** Tareas vivas del perfil (abiertas y hechas), de la más antigua a la más reciente. */
    fun observeTasks(): Flow<List<Task>>

    /** Captura una tarea. Sin [dueDate] va al inbox. */
    suspend fun add(title: String, dueDate: LocalDate? = null, dueTime: LocalTime? = null): TaskResult

    /** Cambia título, fecha y hora de una tarea abierta. [dueDate] `null` la devuelve al inbox. */
    suspend fun update(id: String, title: String, dueDate: LocalDate?, dueTime: LocalTime?): TaskResult

    /** Completa la tarea hoy, o la desmarca si se completó hoy (`canReopen`). */
    suspend fun setDone(id: String, done: Boolean): TaskResult

    /** `+10 MIN` del aviso: mueve solo la hora (`taskSnoozedTime`), vista a las [now]. */
    suspend fun snooze(id: String, now: LocalTime): TaskResult

    /** Borra la tarea (tombstone, nunca `DELETE`). */
    suspend fun delete(id: String): TaskResult
}
