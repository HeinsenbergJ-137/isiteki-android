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
 * Migraciones con los esquemas exportados de `app/schemas/` (ARCHITECTURE.md §5.1). La v2 (datos
 * de prueba con XP) se borra al pasar a la v3 (D-017); desde la v3 toda subida de versión lleva
 * migración real (D-012) y añade aquí su caso con los datos que transforma.
 */
// Nombres con guiones bajos: DEX no admite espacios en nombres de métodos por debajo de API 30.
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, IsitekiDatabase::class.java)

    @Test
    fun una_base_v2_se_borra_al_abrirla_con_la_v3_D017() = runBlocking<Unit> {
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

        // La app abre la base con su configuración real: la v2 se descarta y queda una v3 vacía.
        val room = IsitekiDatabase.build(instrumentation.targetContext, TEST_DB)
        try {
            assertThat(room.profileDao().get()).isNull()
            assertThat(room.habitDao().getAll()).isEmpty()
            assertThat(room.openHelper.readableDatabase.version).isEqualTo(IsitekiDatabase.VERSION)
        } finally {
            room.close()
        }
    }

    @Test
    fun las_migraciones_forman_una_cadena_continua_desde_la_v3() {
        var version = 3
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
