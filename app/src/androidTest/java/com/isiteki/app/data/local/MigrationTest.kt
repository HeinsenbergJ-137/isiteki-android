package com.isiteki.app.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migraciones con los esquemas exportados de `app/schemas/` (ARCHITECTURE.md §5.1). Toda subida de
 * versión lleva migración explícita (D-012, sin excepciones desde D-021) y añade aquí su caso con
 * los datos que transforma.
 */
// Nombres con guiones bajos: DEX no admite espacios en nombres de métodos por debajo de API 30.
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, IsitekiDatabase::class.java)

    @Test
    fun la_migracion_2_a_3_vacia_y_recrea_las_tablas_D021() {
        helper.createDatabase(TEST_DB, 2).use { db ->
            db.execSQL(
                "INSERT INTO profiles VALUES ('p1', 'Neo', '2026-12-01', '07:30', NULL, 1, 1, NULL, 'PENDING', 0)",
            )
            db.execSQL(
                "INSERT INTO habits VALUES ('h1', 'p1', 'Entrenar', 'HEALTH', 'NON_NEGOTIABLE', NULL, 0, " +
                    "'2026-12-01', NULL, 1, 1, NULL, 'PENDING', 0)",
            )
            db.execSQL("INSERT INTO habit_logs VALUES ('l1', 'h1', '2026-12-01', 20, 'HEALTH', 0, 1, 1, NULL, 'PENDING', 0)")
        }

        // Valida además que el esquema resultante es exactamente el de 3.json.
        helper.runMigrationsAndValidate(TEST_DB, 3, true, MIGRATION_2_3).use { db ->
            listOf("profiles", "habits", "habit_schedules", "habit_logs", "morning_reviews").forEach { table ->
                db.query("SELECT COUNT(*) FROM $table").use {
                    it.moveToFirst()
                    assertThat(it.getInt(0)).isEqualTo(0)
                }
            }
        }
    }

    @Test
    fun la_migracion_3_a_4_conserva_el_perfil_y_admite_nacimiento_vacio_D019() {
        helper.createDatabase(TEST_DB, 3).use { db ->
            db.execSQL(
                "INSERT INTO profiles VALUES ('p1', 'Neo', '2026-12-01', '07:30', '1995-06-15', 80, NULL, 1, 2, NULL, " +
                    "'PENDING', 0)",
            )
            db.execSQL(
                "INSERT INTO habits VALUES ('h1', 'p1', 'Entrenar', 'BODY', 'NON_NEGOTIABLE', 45, NULL, 0, " +
                    "'2026-12-01', NULL, 1, 1, NULL, 'PENDING', 0)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 4, true, MIGRATION_3_4).use { db ->
            db.query("SELECT name, birth_date, life_horizon_years, created_at, updated_at FROM profiles WHERE id = 'p1'").use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(it.getString(0)).isEqualTo("Neo")
                assertThat(it.getString(1)).isEqualTo("1995-06-15")
                assertThat(it.getInt(2)).isEqualTo(80)
                assertThat(it.getLong(3)).isEqualTo(1)
                assertThat(it.getLong(4)).isEqualTo(2)
            }
            db.query("SELECT COUNT(*) FROM habits WHERE profile_id = 'p1'").use {
                it.moveToFirst()
                assertThat(it.getInt(0)).isEqualTo(1)
            }
            db.execSQL(
                "INSERT INTO profiles VALUES ('p2', 'Sin', '2026-12-01', '07:30', NULL, 80, NULL, 1, 1, NULL, 'PENDING', 0)",
            )
        }
    }

    @Test
    fun la_migracion_4_a_5_crea_el_yo_futuro_y_no_toca_nada_mas_D025() {
        helper.createDatabase(TEST_DB, 4).use { db ->
            db.execSQL(
                "INSERT INTO profiles VALUES ('p1', 'Neo', '2026-12-01', '07:30', NULL, 80, NULL, 1, 2, NULL, 'PENDING', 0)",
            )
            db.execSQL(
                "INSERT INTO habits VALUES ('h1', 'p1', 'Entrenar', 'BODY', 'NON_NEGOTIABLE', 45, NULL, 0, " +
                    "'2026-12-01', NULL, 1, 1, NULL, 'PENDING', 0)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 5, true, MIGRATION_4_5).use { db ->
            db.query("SELECT name FROM profiles WHERE id = 'p1'").use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(it.getString(0)).isEqualTo("Neo")
            }
            db.query("SELECT COUNT(*) FROM habits").use {
                it.moveToFirst()
                assertThat(it.getInt(0)).isEqualTo(1)
            }
            db.query("SELECT COUNT(*) FROM future_self").use {
                it.moveToFirst()
                assertThat(it.getInt(0)).isEqualTo(0)
            }
            // Sin columnas de sync: el yo futuro nunca se sube (D-024, punto 4).
            db.execSQL("INSERT INTO future_self VALUES ('MIND', 'Leo 20 libros', 500)")
        }
    }

    @Test
    fun la_app_abre_una_base_v2_con_sus_migraciones_sin_borrado_automatico() = runBlocking<Unit> {
        helper.createDatabase(TEST_DB, 2).close()
        val room = IsitekiDatabase.build(instrumentation.targetContext, TEST_DB)
        try {
            assertThat(room.profileDao().get()).isNull()
            assertThat(room.openHelper.readableDatabase.version).isEqualTo(IsitekiDatabase.VERSION)
        } finally {
            room.close()
        }
    }

    @Test
    fun las_migraciones_forman_una_cadena_continua_desde_la_v2() {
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
