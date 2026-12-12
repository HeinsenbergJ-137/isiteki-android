package com.isiteki.app.data.repository

import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.TaskDao
import com.isiteki.app.data.local.TaskEntity
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.Task
import com.isiteki.app.domain.repository.TaskRepository
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.repository.TaskSchedule
import com.isiteki.app.domain.rules.TASKS_OPEN_MAX
import com.isiteki.app.domain.rules.TaskError
import com.isiteki.app.domain.rules.canReopen
import com.isiteki.app.domain.rules.nextTaskVersion
import com.isiteki.app.domain.rules.normalizeLine
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.rules.taskAlarm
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

    override suspend fun update(
        id: String,
        title: String?,
        dueDate: LocalDate?,
        dueTime: LocalTime?,
        seen: TaskSchedule?,
        alarm: Boolean?,
    ): TaskResult = tx.inTransaction {
        val row = when (val found = find(id)) {
            is Found.Row -> found.row
            is Found.Missing -> return@inTransaction found.result
        }
        if (row.completedOn != null) return@inTransaction TaskResult.Locked
        // La fila cambió desde que se abrió la hoja: sin tocar el día ni la hora manda la fila; si no, conflicto.
        val moved = seen != null && seen != row.schedule()
        val wanted = TaskSchedule(dueDate, dueTime)
        if (moved && wanted != seen) return@inTransaction TaskResult.Stale
        val target = if (moved) row.schedule() else wanted
        // Sin título nuevo se queda el de la fila, leído en esta transacción.
        val wantedTitle = title ?: row.title
        val errors = validateTask(wantedTitle, target.date, target.time, dates.currentDate(), previousDate = row.dueDate)
            .let { if (title == null) it - TaskError.TITLE_TOO_LONG else it }
        if (errors.isNotEmpty()) return@inTransaction TaskResult.Invalid(errors)
        val line = checkNotNull(normalizeLine(wantedTitle))
        val ring = taskAlarm(target.time, alarm ?: row.alarm)
        if (line == row.title && target == row.schedule() && ring == row.alarm) return@inTransaction TaskResult.Unchanged(row.toDomain())
        write(row.copy(title = line, dueDate = target.date, dueTime = target.time, alarm = ring))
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
                // Reabrir cuenta para el tope de abiertas, como crear. El título no se revalida: una tarea
                // guardada con reglas anteriores debe poder desmarcarse igual que se marcó.
                if (taskDao.countOpen(row.profileId) >= TASKS_OPEN_MAX) {
                    TaskResult.Invalid(setOf(TaskError.TOO_MANY))
                } else {
                    write(row.copy(completedOn = null, completedAt = null))
                }
            }
        }
    }

    override suspend fun completeFromReminder(id: String, announced: TaskSchedule): TaskResult = tx.inTransaction {
        val row = when (val found = find(id)) {
            is Found.Row -> found.row
            is Found.Missing -> return@inTransaction found.result
        }
        when {
            row.completedOn != null -> TaskResult.Unchanged(row.toDomain())
            // El aviso anunciaba otra programación: la tarea se movió o volvió al inbox después.
            row.schedule() != announced -> TaskResult.Stale
            else -> write(row.copy(completedOn = dates.currentDate(), completedAt = dates.nowMillis()))
        }
    }

    override suspend fun snooze(id: String, announced: TaskSchedule, now: () -> LocalTime): TaskResult = tx.inTransaction {
        val row = when (val found = find(id)) {
            is Found.Row -> found.row
            is Found.Missing -> return@inTransaction found.result
        }
        // Solo el aviso vigente de hoy aplaza: tras el primer `+10 MIN` la hora ya es otra y el segundo caduca.
        if (row.completedOn != null || row.schedule() != announced || row.dueDate != dates.currentDate()) {
            return@inTransaction TaskResult.Stale
        }
        val time = taskSnoozedTime(row.toDomain(), now()) ?: return@inTransaction TaskResult.Locked
        write(row.copy(dueTime = time))
    }

    override suspend fun delete(id: String): TaskResult = tx.inTransaction {
        val row = when (val found = find(id)) {
            is Found.Row -> found.row
            is Found.Missing -> return@inTransaction found.result
        }
        val deleted = row.copy(sync = row.sync.touched(nextVersion(row), deleted = true))
        taskDao.upsert(deleted)
        TaskResult.Ok(deleted.toDomain())
    }

    private suspend fun write(row: TaskEntity): TaskResult {
        val touched = row.copy(sync = row.sync.touched(nextVersion(row)))
        taskDao.upsert(touched)
        return TaskResult.Ok(touched.toDomain())
    }

    /**
     * `updated_at` de una escritura: nunca menor ni igual que el de la versión que se cambia, aunque el
     * reloj vaya atrás o llegara de un móvil adelantado. Así la nube no la rechaza por «más antigua» y
     * dos escrituras seguidas nunca se confunden al marcarlas subidas.
     */
    private fun nextVersion(row: TaskEntity): Long = nextTaskVersion(dates.nowMillis(), row.sync.updatedAt)

    private fun TaskEntity.schedule() = TaskSchedule(dueDate, dueTime)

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
