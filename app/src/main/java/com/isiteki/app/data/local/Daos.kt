package com.isiteki.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// DAOs mínimos de la Fase 1. Las consultas reales se añaden en la Fase 2.

@Dao
interface MissionDao {
    @Query("SELECT * FROM missions ORDER BY id")
    fun observeAll(): Flow<List<MissionEntity>>

    @Upsert
    suspend fun upsert(mission: MissionEntity): Long
}

@Dao
interface CompletionDao {
    @Query("SELECT * FROM completions ORDER BY date")
    fun observeAll(): Flow<List<CompletionEntity>>

    @Upsert
    suspend fun upsert(completion: CompletionEntity): Long
}
