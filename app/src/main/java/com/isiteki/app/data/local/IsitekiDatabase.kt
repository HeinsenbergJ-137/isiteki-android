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
        FutureSelfEntity::class,
        HabitDayPlanEntity::class,
        MonthPlanEntity::class,
        DayNoteEntity::class,
        MilestoneEntity::class,
        MilestoneSeedEntity::class,
        LifeMarkEntity::class,
        TaskEntity::class,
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
    abstract fun futureSelfDao(): FutureSelfDao
    abstract fun habitDayPlanDao(): HabitDayPlanDao
    abstract fun monthPlanDao(): MonthPlanDao
    abstract fun dayNoteDao(): DayNoteDao
    abstract fun milestoneDao(): MilestoneDao
    abstract fun lifeMarkDao(): LifeMarkDao
    abstract fun taskDao(): TaskDao

    companion object {
        /** Versión del esquema. Subirla exige el JSON de `app/schemas/` y una migración (ARCHITECTURE.md §5.1). */
        const val VERSION = 10

        const val NAME = "isiteki.db"

        /** Base del modo prueba (D-019): nunca se mezcla con la real. */
        const val TEST_NAME = "isiteki-prueba.db"

        fun build(context: Context, name: String = NAME): IsitekiDatabase =
            Room.databaseBuilder(context, IsitekiDatabase::class.java, name)
                // D-012 sin excepciones (D-021): ninguna migración destructiva. Una versión sin
                // migración hace fallar la apertura en lugar de borrar los datos del usuario.
                .addMigrations(*ALL_MIGRATIONS)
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
