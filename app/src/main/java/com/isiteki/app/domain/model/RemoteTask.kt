package com.isiteki.app.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Una tarea tal como viaja entre el móvil y la nube (D-044): los campos de [Task], el borrado
 * (tombstone) y los instantes del cliente que deciden el último que escribe.
 *
 * @param revision revisión de la nube; `null` en lo que el móvil aún no subió.
 */
data class RemoteTask(
    val id: String,
    val title: String,
    val createdOn: LocalDate,
    val dueDate: LocalDate?,
    val dueTime: LocalTime?,
    val completedOn: LocalDate?,
    val completedAtMillis: Long?,
    val alarm: Boolean,
    val isDeleted: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val revision: Long? = null,
)

/** Cuenta con la que el móvil sincroniza (D-044). */
data class Account(val userId: String, val email: String)
