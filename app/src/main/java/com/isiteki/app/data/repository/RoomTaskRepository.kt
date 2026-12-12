package com.isiteki.app.data.repository

import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TaskDao
import com.isiteki.app.data.local.TaskEntity
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.Task
import com.isiteki.app.domain.repository.TaskRepository
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.rules.canReopen
import com.isiteki.app.domain.rules.normalizeLine
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.taskSnoozedTime
import com.isiteki.app.domain.rules.validateTask
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Implementación Room de las tareas sueltas (D-041). Tabla sincronizable: toda escritura deja la fila
// PENDING (`SyncColumns`) y borrar es un tombstone. El repositorio no decide: valida con `TaskRules`.

class RoomTaskRepository(
    private val profileDao: ProfileDao,
    private val taskDao: TaskDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : TaskRepository {

    override fun observeTasks(): Flow<List<Task>> = combine(profileDao.observe(), taskDao.observeActive()) { profile, rows ->
        if (profile == null) emptyList() else rows.filter { it.profileId == profile.id }.map { it.toDomain() }
    }

    override suspend fun add(title: String, dueDate: LocalDate?, dueTime: LocalTime?): TaskResult = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction TaskResult.NoProfile
        val today = dates.currentDate()
        val errors = validateTask(title, dueDate, dueTime, today, otherOpen = taskDao.countOpen(profile.id))
        if (errors.isNotEmpty()) return@inTransaction TaskResult.Invalid(errors)
        val row = TaskEntity(
            id = randomId(),
            profileId = profile.id,
            title = checkNotNull(normalizeLine(title)),
            createdOn = today,
            dueDate = dueDate,
            dueTime = dueTime,
            completedOn = null,
            completedAt = null,
            sync = SyncColumns.new(dates.nowMillis()),
        )
        taskDao.upsert(row)
        TaskResult.Ok(row.toDomain())
    }

    override suspend fun update(id: String, title: String, dueDate: LocalDate?, dueTime: LocalTime?): TaskResult = tx.inTransaction {
        val row = when (val found = find(id)) {
            is Found.Row -> found.row
            is Found.Missing -> return@inTransaction found.result
        }
        if (row.completedOn != null) return@inTransaction TaskResult.Locked
        val errors = validateTask(title, dueDate, dueTime, dates.currentDate(), previousDate = row.dueDate)
        if (errors.isNotEmpty()) return@inTransaction TaskResult.Invalid(errors)
        val line = checkNotNull(normalizeLine(title))
        if (line == row.title && dueDate == row.dueDate && dueTime == row.dueTime) return@inTransaction TaskResult.Unchanged(row.toDomain())
        write(row.copy(title = line, dueDate = dueDate, dueTime = dueTime))
    }

    override suspend fun setDone(id: String, done: Boolean): TaskResult = tx.inTransaction {
        val row = when (val found = find(id)) {
            is Found.Row -> found.row
            is Found.Missing -> return@inTransaction found.result
        }
        val today = dates.currentDate()
        val isDone = row.completedOn != null
        when {
            done == isDone -> TaskResult.Unchanged(row.toDomain())
            done -> write(row.copy(completedOn = today, completedAt = dates.nowMillis()))
            !canReopen(row.toDomain(), today) -> TaskResult.Locked
            else -> {
                // Reabrir cuenta para el tope de abiertas, como crear.
                val errors = validateTask(row.title, row.dueDate, row.dueTime, today, row.dueDate, taskDao.countOpen(row.profileId))
                if (errors.isNotEmpty()) TaskResult.Invalid(errors) else write(row.copy(completedOn = null, completedAt = null))
            }
        }
    }

    override suspend fun snooze(id: String, now: LocalTime): TaskResult = tx.inTransaction {
        val row = when (val found = find(id)) {
            is Found.Row -> found.row
            is Found.Missing -> return@inTransaction found.result
        }
        // Solo se aplaza el aviso de hoy: uno antiguo (la tarea se movió de día) no toca nada.
        if (row.dueDate != dates.currentDate()) return@inTransaction TaskResult.Locked
        val time = taskSnoozedTime(row.toDomain(), now) ?: return@inTransaction TaskResult.Locked
        write(row.copy(dueTime = time))
    }

    override suspend fun delete(id: String): TaskResult = tx.inTransaction {
        val row = when (val found = find(id)) {
            is Found.Row -> found.row
            is Found.Missing -> return@inTransaction found.result
        }
        val deleted = row.copy(sync = row.sync.touched(dates.nowMillis(), deleted = true))
        taskDao.upsert(deleted)
        TaskResult.Ok(deleted.toDomain())
    }

    private suspend fun write(row: TaskEntity): TaskResult {
        val touched = row.copy(sync = row.sync.touched(dates.nowMillis()))
        taskDao.upsert(touched)
        return TaskResult.Ok(touched.toDomain())
    }

    private sealed interface Found {
        data class Row(val row: TaskEntity) : Found
        data class Missing(val result: TaskResult) : Found
    }

    /** La tarea viva [id] del perfil actual, o por qué no se puede escribir. */
    private suspend fun find(id: String): Found {
        val profile = profileDao.get() ?: return Found.Missing(TaskResult.NoProfile)
        val row = taskDao.get(id)?.takeIf { it.profileId == profile.id } ?: return Found.Missing(TaskResult.NotFound)
        return Found.Row(row)
    }
}
