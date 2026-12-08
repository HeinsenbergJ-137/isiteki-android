package com.isiteki.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.withTransaction

@Database(
    entities = [
        ProfileEntity::class,
        HabitEntity::class,
        HabitScheduleEntity::class,
        HabitLogEntity::class,
        MorningReviewEntity::class,
    ],
    version = IsitekiDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class IsitekiDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun habitDao(): HabitDao
    abstract fun habitScheduleDao(): HabitScheduleDao
    abstract fun habitLogDao(): HabitLogDao
    abstract fun morningReviewDao(): MorningReviewDao

    companion object {
        /** Versión del esquema. Subirla exige el JSON de `app/schemas/` y una migración (ARCHITECTURE.md §5.1). */
        const val VERSION = 3

        const val NAME = "isiteki.db"

        fun build(context: Context, name: String = NAME): IsitekiDatabase =
            Room.databaseBuilder(context, IsitekiDatabase::class.java, name)
                // D-012: sin migración destructiva. Una versión sin migración hace fallar la apertura
                // en lugar de borrar los datos del usuario. Única excepción, D-017: la v2 (datos de
                // prueba anteriores al tiempo invertido) se borra al pasar a la v3.
                .addMigrations(*ALL_MIGRATIONS)
                .fallbackToDestructiveMigrationFrom(dropAllTables = true, 2)
                .build()
    }
}

/** Ejecuta un bloque de escrituras de forma atómica: o se aplica todo o nada. */
interface TransactionRunner {
    suspend fun <R> inTransaction(block: suspend () -> R): R
}

class RoomTransactionRunner(private val db: IsitekiDatabase) : TransactionRunner {
    override suspend fun <R> inTransaction(block: suspend () -> R): R = db.withTransaction(block)
}
