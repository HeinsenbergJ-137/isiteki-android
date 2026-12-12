package com.isiteki.app.data.repository

import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.data.local.SyncStatus
import com.isiteki.app.data.local.TaskDao
import com.isiteki.app.data.local.TaskEntity
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.RemoteTask
import com.isiteki.app.domain.repository.LinkResult
import com.isiteki.app.domain.repository.TaskSyncLocal
import com.isiteki.app.domain.rules.LocalSyncState
import com.isiteki.app.domain.rules.MergeDecision
import com.isiteki.app.domain.rules.mergeRemote
import com.isiteki.app.domain.time.DateProvider

/** El lado Room de la sincronización de tareas (D-044). Cada operación es una transacción. */
class RoomTaskSyncLocal(
    private val profileDao: ProfileDao,
    private val taskDao: TaskDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : TaskSyncLocal {

    override suspend fun link(userId: String): LinkResult = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction LinkResult.NO_PROFILE
        when (profile.remoteUserId) {
            userId -> LinkResult.OK
            null -> {
                profileDao.upsert(profile.copy(remoteUserId = userId, sync = profile.sync.touched(dates.nowMillis())))
                LinkResult.OK
            }
            else -> LinkResult.OTHER_ACCOUNT
        }
    }

    override suspend fun pending(): List<RemoteTask> = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction emptyList()
        taskDao.pending(profile.id).map { it.toRemote() }
    }

    override suspend fun markSynced(pushed: List<RemoteTask>, accepted: List<RemoteTask>) = tx.inTransaction {
        val revisions = accepted.associate { it.id to it.revision }
        pushed.forEach { sent ->
            val row = taskDao.getAny(sent.id) ?: return@forEach
            // Cambió otra vez mientras subía: sigue pendiente y se subirá en la próxima.
            if (row.sync.updatedAt != sent.updatedAtMillis || row.sync.isDeleted != sent.isDeleted) return@forEach
            val revision = revisions[sent.id] ?: row.sync.serverRevision
            taskDao.upsert(row.copy(sync = row.sync.copy(syncStatus = SyncStatus.SYNCED, serverRevision = revision)))
        }
    }

    override suspend fun applyRemote(rows: List<RemoteTask>) = tx.inTransaction {
        val profile = profileDao.get() ?: return@inTransaction
        rows.forEach { remote ->
            val row = taskDao.getAny(remote.id)
            // Una tarea de otro perfil del móvil (no debería pasar) no se toca.
            if (row != null && row.profileId != profile.id) return@forEach
            val state = row?.let { LocalSyncState(it.sync.updatedAt, it.sync.syncStatus == SyncStatus.PENDING, it.sync.isDeleted) }
            if (mergeRemote(state, remote) == MergeDecision.APPLY) taskDao.upsert(remote.toEntity(profile.id))
        }
    }
}

internal fun TaskEntity.toRemote() = RemoteTask(
    id = id,
    title = title,
    createdOn = createdOn,
    dueDate = dueDate,
    dueTime = dueTime,
    completedOn = completedOn,
    completedAtMillis = completedAt,
    alarm = alarm,
    isDeleted = sync.isDeleted,
    createdAtMillis = sync.createdAt,
    updatedAtMillis = sync.updatedAt,
    revision = sync.serverRevision,
)

internal fun RemoteTask.toEntity(profileId: String) = TaskEntity(
    id = id,
    profileId = profileId,
    title = title,
    createdOn = createdOn,
    dueDate = dueDate,
    dueTime = dueTime,
    completedOn = completedOn,
    completedAt = completedAtMillis,
    alarm = alarm && dueTime != null,
    sync = SyncColumns(
        createdAt = createdAtMillis,
        updatedAt = updatedAtMillis,
        serverRevision = revision,
        syncStatus = SyncStatus.SYNCED,
        isDeleted = isDeleted,
    ),
)
