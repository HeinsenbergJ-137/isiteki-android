package com.isiteki.app.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migraciones con los esquemas exportados de `app/schemas/` (ARCHITECTURE.md §5.1). Parte de la
 * versión 2 (la instalada en los móviles) con datos de ejemplo, migra con [ALL_MIGRATIONS] hasta
 * [IsitekiDatabase.VERSION] y comprueba que el esquema es el esperado y que los datos siguen ahí.
 * Cada migración nueva añade aquí su caso con los datos que transforma.
 */
// Nombres con guiones bajos: DEX no admite espacios en nombres de métodos por debajo de API 30.
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, IsitekiDatabase::class.java)

    @Test
    fun una_base_v2_con_datos_migra_hasta_la_ultima_version_sin_perderlos() = runBlocking<Unit> {
        helper.createDatabase(TEST_DB, 2).use { db ->
            db.execSQL(
                "INSERT INTO profiles VALUES ('p1', 'Neo', '2026-12-01', '07:30', NULL, 1, 1, NULL, 'PENDING', 0)",
            )
            db.execSQL(
                "INSERT INTO habits VALUES ('h1', 'p1', 'Entrenar', 'HEALTH', 'NON_NEGOTIABLE', NULL, 0, " +
                    "'2026-12-01', NULL, 1, 1, NULL, 'PENDING', 0)",
            )
            db.execSQL("INSERT INTO habit_schedules VALUES ('s1', 'h1', '2026-12-01', '1,2,3,4,5,6,7', 1, 1, NULL, 'PENDING', 0)")
            db.execSQL("INSERT INTO habit_logs VALUES ('l1', 'h1', '2026-12-01', 20, 'HEALTH', 0, 1, 1, NULL, 'PENDING', 0)")
            db.execSQL("INSERT INTO morning_reviews VALUES ('r1', 'p1', '2026-12-01', 7.5, 'Hito', 1, 1, NULL, 'PENDING', 0)")
        }

        // Valida tablas, columnas e índices contra el JSON de la última versión.
        helper.runMigrationsAndValidate(TEST_DB, IsitekiDatabase.VERSION, true, *ALL_MIGRATIONS).close()

        // La app real abre la base migrada sin recurrir a la migración destructiva.
        val room = Room.databaseBuilder(instrumentation.targetContext, IsitekiDatabase::class.java, TEST_DB)
            .addMigrations(*ALL_MIGRATIONS)
            .build()
        try {
            assertThat(room.profileDao().get()?.name).isEqualTo("Neo")
            val habit = room.habitDao().getAll().single()
            assertThat(habit.title).isEqualTo("Entrenar")
            assertThat(room.habitScheduleDao().getForHabit("h1")).hasSize(1)
            assertThat(room.habitLogDao().getActiveOn(LocalDate(2026, 12, 1)).single().xpAwarded).isEqualTo(20)
            assertThat(room.morningReviewDao().find("p1", LocalDate(2026, 12, 1))?.memorableMoment).isEqualTo("Hito")
        } finally {
            room.close()
        }
    }

    @Test
    fun las_migraciones_forman_una_cadena_continua_hasta_la_ultima_version() {
        var version = 2
        ALL_MIGRATIONS.sortedBy { it.startVersion }.forEach {
            assertThat(it.startVersion).isEqualTo(version)
            assertThat(it.endVersion).isEqualTo(version + 1)
            version = it.endVersion
        }
        assertThat(version).isEqualTo(IsitekiDatabase.VERSION)
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
    }
}
