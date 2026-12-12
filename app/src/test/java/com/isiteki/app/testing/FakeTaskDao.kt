package com.isiteki.app.testing

import com.isiteki.app.data.local.TaskDao
import com.isiteki.app.data.local.TaskEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO falso de `tasks` (v10, D-041) sobre la tabla y la transacción de [FakeDatabase]: lee la copia
 * de trabajo y publica solo lo confirmado ([published]). Mismos filtros que las consultas de Room.
 */
class FakeTaskDao(
    private val table: FakeDatabase.Table<TaskEntity>,
    private val published: ((Map<String, TaskEntity>) -> List<TaskEntity>) -> Flow<List<TaskEntity>>,
) : TaskDao {
    private fun active(rows: Map<String, TaskEntity>) =
        rows.values.filter { !it.sync.isDeleted }.sortedWith(compareBy({ it.sync.createdAt }, { it.id }))

    override fun observeActive(): Flow<List<TaskEntity>> = published(::active)

    override suspend fun get(id: String): TaskEntity? = table.value[id]?.takeIf { !it.sync.isDeleted }

    override suspend fun countOpen(profileId: String): Int =
        active(table.value).count { it.profileId == profileId && it.completedOn == null }

    override suspend fun upsert(task: TaskEntity) {
        table.value += task.id to task
    }
}
