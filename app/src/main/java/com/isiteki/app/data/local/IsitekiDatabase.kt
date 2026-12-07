package com.isiteki.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [MissionEntity::class, CompletionEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class IsitekiDatabase : RoomDatabase() {
    abstract fun missionDao(): MissionDao
    abstract fun completionDao(): CompletionDao

    companion object {
        fun build(context: Context): IsitekiDatabase =
            Room.databaseBuilder(context, IsitekiDatabase::class.java, "isiteki.db").build()
    }
}
