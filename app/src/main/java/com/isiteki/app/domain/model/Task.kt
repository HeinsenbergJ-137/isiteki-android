package com.isiteki.app.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Tarea suelta (D-041): algo que se hace **una vez**, a diferencia de un hábito. No da horas ni toca
 * racha, semana ni hitos: el personaje solo progresa con hábitos.
 *
 * @param dueDate día local en que toca, o `null` si sigue en el inbox (sin clarificar).
 * @param dueTime hora local del aviso; solo tiene sentido con [dueDate].
 * @param completedOn día local en que se completó, o `null` si sigue abierta.
 * @param createdOn día local de alta.
 * @param createdAtMillis instante de alta: solo ordena (lo último capturado, arriba), nunca decide el día.
 * @param alarm su aviso suena como alarma (D-042); solo con [dueTime].
 */
data class Task(
    val id: String,
    val title: String,
    val createdOn: LocalDate,
    val dueDate: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val completedOn: LocalDate? = null,
    val createdAtMillis: Long = 0,
    val alarm: Boolean = false,
) {
    val isDone: Boolean get() = completedOn != null
}
