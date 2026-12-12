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
        // Una fila en cada tabla v4, con minutos y área congelados distintos de los del hábito (D-015).
        helper.createDatabase(TEST_DB, 4).use { db ->
            V4_ROWS.forEach(db::execSQL)
        }

        helper.runMigrationsAndValidate(TEST_DB, 5, true, MIGRATION_4_5).use { db ->
            V4_CHECKS.forEach { (sql, expected) ->
                db.query(sql).use { c ->
                    assertThat(c.moveToFirst()).isTrue()
                    val row = (0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }
                    assertThat(row).isEqualTo(expected)
                    assertThat(c.moveToNext()).isFalse()
                }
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
    fun la_migracion_5_a_6_deja_los_habitos_sin_hora_y_crea_los_planes_D028() {
        // Las mismas filas que en la v4 (la v5 no cambió esas tablas) más el yo futuro.
        helper.createDatabase(TEST_DB, 5).use { db ->
            V4_ROWS.forEach(db::execSQL)
            db.execSQL("INSERT INTO future_self VALUES ('MIND', 'Leo 20 libros', 500)")
        }

        helper.runMigrationsAndValidate(TEST_DB, 6, true, MIGRATION_5_6).use { db ->
            // Ninguna fila v5 cambia.
            V4_CHECKS.forEach { (sql, expected) ->
                db.query(sql).use { c ->
                    assertThat(c.moveToFirst()).isTrue()
                    val row = (0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }
                    assertThat(row).isEqualTo(expected)
                    assertThat(c.moveToNext()).isFalse()
                }
            }
            db.query("SELECT area, phrase, goal_hours FROM future_self").use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(listOf(it.getString(0), it.getString(1), it.getInt(2))).isEqualTo(listOf("MIND", "Leo 20 libros", 500))
            }
            // Los hábitos existentes quedan sin hora.
            db.query("SELECT start_time FROM habits WHERE id = 'h1'").use {
                assertThat(it.moveToFirst()).isTrue()
                assertThat(it.isNull(0)).isTrue()
            }
            db.query("SELECT COUNT(*) FROM habit_day_plans").use {
                it.moveToFirst()
                assertThat(it.getInt(0)).isEqualTo(0)
            }
            // La tabla nueva admite un plan con columnas de sync y su clave única (hábito, día).
            db.execSQL(PLAN_ROW)
            val duplicate = runCatching { db.execSQL(PLAN_ROW.replace("'pl1'", "'pl2'")) }
            assertThat(duplicate.isFailure).isTrue()
        }
    }

    @Test
    fun la_migracion_6_a_7_lleva_lo_mejor_del_dia_a_day_notes_y_conserva_todo_D031() {
        // Las filas v4 (con una revisión tumbada con momento), el yo futuro, un plan y más revisiones.
        helper.createDatabase(TEST_DB, 6).use { db ->
            V4_ROWS.forEach(db::execSQL)
            db.execSQL("INSERT INTO future_self VALUES ('MIND', 'Leo 20 libros', 500)")
            db.execSQL(PLAN_ROW)
            V6_REVIEWS.forEach(db::execSQL)
        }

        helper.runMigrationsAndValidate(TEST_DB, 7, true, MIGRATION_6_7).use { db ->
            // Ninguna fila v6 cambia (las revisiones se comprueban aparte: ahora hay 6).
            V4_CHECKS.dropLast(1).forEach { (sql, expected) ->
                db.query(sql).use { c ->
                    assertThat(c.moveToFirst()).isTrue()
                    assertThat((0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }).isEqualTo(expected)
                    assertThat(c.moveToNext()).isFalse()
                }
            }
            db.query("${V4_CHECKS.last().first} WHERE id = 'r1'").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat((0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }).isEqualTo(V4_CHECKS.last().second)
            }
            assertThat(texts(db, "SELECT memorable_moment FROM morning_reviews ORDER BY local_date"))
                .containsExactly("Cena con amigos", "  Concierto en vivo  ", "   ", null, "\t", " Viaje\n\ta  Roma ").inOrder()
            assertThat(texts(db, "SELECT id || '|' || skipped FROM habit_day_plans")).containsExactly("pl1|1")
            assertThat(texts(db, "SELECT phrase FROM future_self")).containsExactly("Leo 20 libros")
            // Solo el momento no vacío de una revisión viva pasa a day_notes, normalizado como lo escribe
            // la app (tabuladores y saltos colapsados, sin bordes) y en su día. Un tabulador solo no pasa.
            assertThat(texts(db, "SELECT local_date || '|' || best_of_day FROM day_notes ORDER BY local_date"))
                .containsExactly("2026-12-05|Concierto en vivo", "2026-12-09|Viaje a Roma").inOrder()
            // Ningún hábito tiene cambios pendientes.
            assertThat(
                texts(
                    db,
                    "SELECT COALESCE(pending_from, pending_title, pending_area, pending_type, pending_minutes, pending_start_time) " +
                        "FROM habits",
                ),
            ).containsExactly(null)
            assertThat(texts(db, "SELECT pending_clear_time FROM habits")).containsExactly("0")
            // month_plans es local (sin sync) y empieza vacía.
            assertThat(texts(db, "SELECT month FROM month_plans")).isEmpty()
            db.execSQL("INSERT INTO month_plans VALUES ('2027-01', 'Una cosa a la vez.', 'API', NULL, NULL, 1, 0, 0, 5)")
            assertThat(texts(db, "SELECT mantra FROM month_plans")).containsExactly("Una cosa a la vez.")
        }
    }

    @Test
    fun la_migracion_7_a_8_anade_el_animo_vacio_y_crea_los_hitos_D034_D035() {
        helper.createDatabase(TEST_DB, 7).use { db ->
            V4_ROWS.forEach(db::execSQL)
            db.execSQL("INSERT INTO future_self VALUES ('MIND', 'Leo 20 libros', 500)")
            db.execSQL(PLAN_ROW)
            V6_REVIEWS.forEach(db::execSQL)
            db.execSQL("INSERT INTO day_notes VALUES ('2026-12-05', 'Concierto en vivo')")
        }

        helper.runMigrationsAndValidate(TEST_DB, 8, true, MIGRATION_7_8).use { db ->
            // Ninguna fila v7 cambia: las de la v4 (revisión tumbada incluida), el plan, el yo futuro y la nota.
            V4_CHECKS.dropLast(1).forEach { (sql, expected) ->
                db.query(sql).use { c ->
                    assertThat(c.moveToFirst()).isTrue()
                    assertThat((0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }).isEqualTo(expected)
                    assertThat(c.moveToNext()).isFalse()
                }
            }
            db.query("${V4_CHECKS.last().first} WHERE id = 'r1'").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat((0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }).isEqualTo(V4_CHECKS.last().second)
            }
            assertThat(texts(db, "SELECT id || '|' || skipped FROM habit_day_plans")).containsExactly("pl1|1")
            assertThat(texts(db, "SELECT phrase FROM future_self")).containsExactly("Leo 20 libros")
            assertThat(texts(db, "SELECT best_of_day FROM day_notes")).containsExactly("Concierto en vivo")
            // Las 6 revisiones siguen y ninguna tiene ánimo.
            assertThat(texts(db, "SELECT mood FROM morning_reviews")).containsExactly(null, null, null, null, null, null)
            db.execSQL("UPDATE morning_reviews SET mood = 2 WHERE id = 'r2'")
            assertThat(texts(db, "SELECT mood FROM morning_reviews WHERE id = 'r2'")).containsExactly("2")
            // milestones es local (sin sync), empieza vacía y su id no se repite.
            assertThat(texts(db, "SELECT id FROM milestones")).isEmpty()
            db.execSQL("INSERT INTO milestones VALUES ('STREAK|7', 'STREAK', 7, NULL, '2026-12-08', 0)")
            val duplicate = runCatching { db.execSQL("INSERT INTO milestones VALUES ('STREAK|7', 'STREAK', 7, NULL, '2026-12-09', 1)") }
            assertThat(duplicate.isFailure).isTrue()
            assertThat(texts(db, "SELECT achieved_on || '|' || celebrated FROM milestones")).containsExactly("2026-12-08|0")
            // milestone_seeds (local) empieza vacía: el primer perfil se siembra en la app, no en SQL.
            assertThat(texts(db, "SELECT profile_id FROM milestone_seeds")).isEmpty()
            db.execSQL("INSERT INTO milestone_seeds VALUES ('p1')")
            assertThat(runCatching { db.execSQL("INSERT INTO milestone_seeds VALUES ('p1')") }.isFailure).isTrue()
        }
    }

    @Test
    fun la_migracion_8_a_9_anade_reflexion_y_protagonista_vacios_y_crea_las_marcas_de_vida_D039() {
        helper.createDatabase(TEST_DB, 8).use { db ->
            V4_ROWS.forEach(db::execSQL)
            db.execSQL("INSERT INTO future_self VALUES ('MIND', 'Leo 20 libros', 500)")
            db.execSQL(PLAN_ROW)
            V6_REVIEWS.forEach(db::execSQL)
            db.execSQL("UPDATE morning_reviews SET mood = 4 WHERE id = 'r2'")
            db.execSQL("INSERT INTO day_notes VALUES ('2026-12-05', 'Concierto en vivo')")
            db.execSQL("INSERT INTO month_plans VALUES ('2026-12', 'Una cosa a la vez.', 'API', NULL, NULL, 1, 0, 0, 5)")
            db.execSQL("INSERT INTO milestones VALUES ('STREAK|7', 'STREAK', 7, NULL, '2026-12-08', 1)")
            db.execSQL("INSERT INTO milestone_seeds VALUES ('p1')")
        }

        helper.runMigrationsAndValidate(TEST_DB, 9, true, MIGRATION_8_9).use { db ->
            // Ninguna fila v8 cambia: las de la v4, el plan del día, el yo futuro, la nota, el ánimo y los hitos.
            V4_CHECKS.dropLast(1).forEach { (sql, expected) ->
                db.query(sql).use { c ->
                    assertThat(c.moveToFirst()).isTrue()
                    assertThat((0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }).isEqualTo(expected)
                    assertThat(c.moveToNext()).isFalse()
                }
            }
            db.query("${V4_CHECKS.last().first} WHERE id = 'r1'").use { c ->
                assertThat(c.moveToFirst()).isTrue()
                assertThat((0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }).isEqualTo(V4_CHECKS.last().second)
            }
            assertThat(texts(db, "SELECT id || '|' || skipped FROM habit_day_plans")).containsExactly("pl1|1")
            assertThat(texts(db, "SELECT phrase FROM future_self")).containsExactly("Leo 20 libros")
            assertThat(texts(db, "SELECT best_of_day FROM day_notes")).containsExactly("Concierto en vivo")
            assertThat(texts(db, "SELECT mood FROM morning_reviews WHERE id = 'r2'")).containsExactly("4")
            assertThat(texts(db, "SELECT achieved_on || '|' || celebrated FROM milestones")).containsExactly("2026-12-08|1")
            assertThat(texts(db, "SELECT profile_id FROM milestone_seeds")).containsExactly("p1")
            // El plan del mes conserva mantra, objetivo y preparación; reflexión y protagonista, vacíos.
            assertThat(
                texts(db, "SELECT month || '|' || mantra || '|' || goal_1 || '|' || goal_1_done || '|' || prepared_at FROM month_plans"),
            ).containsExactly("2026-12|Una cosa a la vez.|API|1|5")
            assertThat(
                texts(db, "SELECT COALESCE(reflection_focus, reflection_energy, reflection_progress, lead_habit_id) FROM month_plans"),
            ).containsExactly(null)
            db.execSQL("UPDATE month_plans SET reflection_focus = 7, reflection_energy = 5, reflection_progress = 8, lead_habit_id = 'h1'")
            assertThat(
                texts(db, "SELECT reflection_focus || reflection_energy || reflection_progress || lead_habit_id FROM month_plans"),
            ).containsExactly("758h1")
            // life_marks es local (sin sync), empieza vacía y su id no se repite.
            assertThat(texts(db, "SELECT id FROM life_marks")).isEmpty()
            db.execSQL("INSERT INTO life_marks VALUES ('m1', 'p1', '2027-03-12', 'Cumpleaños de mamá', 1)")
            assertThat(runCatching { db.execSQL("INSERT INTO life_marks VALUES ('m1', 'p1', '2027-03-13', 'Otra', 2)") }.isFailure).isTrue()
            assertThat(texts(db, "SELECT date || '|' || label FROM life_marks")).containsExactly("2027-03-12|Cumpleaños de mamá")
        }
    }

    @Test
    fun la_migracion_9_a_10_crea_las_tareas_vacias_y_no_toca_ninguna_fila_D041() {
        helper.createDatabase(TEST_DB, 9).use { db ->
            V4_ROWS.forEach(db::execSQL)
            db.execSQL(PLAN_ROW)
            db.execSQL("INSERT INTO day_notes VALUES ('2026-12-05', 'Concierto en vivo')")
            db.execSQL("INSERT INTO life_marks VALUES ('m1', 'p1', '2027-03-12', 'Cumpleaños de mamá', 1)")
        }

        helper.runMigrationsAndValidate(TEST_DB, 10, true, MIGRATION_9_10).use { db ->
            // Ninguna fila v9 cambia.
            V4_CHECKS.forEach { (sql, expected) ->
                db.query(sql).use { c ->
                    assertThat(c.moveToFirst()).isTrue()
                    assertThat((0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }).isEqualTo(expected)
                    assertThat(c.moveToNext()).isFalse()
                }
            }
            assertThat(texts(db, "SELECT id || '|' || skipped FROM habit_day_plans")).containsExactly("pl1|1")
            assertThat(texts(db, "SELECT best_of_day FROM day_notes")).containsExactly("Concierto en vivo")
            assertThat(texts(db, "SELECT label FROM life_marks")).containsExactly("Cumpleaños de mamá")
            // tasks empieza vacía; una tarea del inbox (sin fecha, hora ni completada) y su id no se repite.
            assertThat(texts(db, "SELECT id FROM tasks")).isEmpty()
            val inbox = "INSERT INTO tasks (id, profile_id, title, created_on, due_date, due_time, completed_on, completed_at, " +
                "created_at, updated_at, server_revision, sync_status, is_deleted) " +
                "VALUES ('t1', 'p1', 'Llamar al banco', '2026-12-10', NULL, NULL, NULL, NULL, 1, 1, NULL, 'PENDING', 0)"
            db.execSQL(inbox)
            assertThat(runCatching { db.execSQL(inbox) }.isFailure).isTrue()
            db.execSQL("UPDATE tasks SET due_date = '2026-12-11', due_time = '09:00', completed_on = '2026-12-11', completed_at = 5")
            assertThat(texts(db, "SELECT due_date || '|' || due_time || '|' || completed_on || '|' || completed_at FROM tasks"))
                .containsExactly("2026-12-11|09:00|2026-12-11|5")
            // La clave foránea al perfil se cumple: una tarea de un perfil que no existe no entra.
            db.execSQL("PRAGMA foreign_keys = ON")
            assertThat(runCatching { db.execSQL(inbox.replace("'t1', 'p1'", "'t2', 'nadie'")) }.isFailure).isTrue()
        }
    }

    @Test
    fun la_migracion_10_a_11_pone_las_alarmas_apagadas_y_no_toca_ninguna_fila_D042() {
        helper.createDatabase(TEST_DB, 10).use { db ->
            V4_ROWS.forEach(db::execSQL)
            db.execSQL(
                "INSERT INTO tasks (id, profile_id, title, created_on, due_date, due_time, completed_on, completed_at, " +
                    "created_at, updated_at, server_revision, sync_status, is_deleted) " +
                    "VALUES ('t1', 'p1', 'Llamar al banco', '2026-12-10', '2026-12-11', '09:00', NULL, NULL, 1, 1, NULL, 'PENDING', 0)",
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 11, true, MIGRATION_10_11).use { db ->
            V4_CHECKS.forEach { (sql, expected) ->
                db.query(sql).use { c ->
                    assertThat(c.moveToFirst()).isTrue()
                    assertThat((0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }).isEqualTo(expected)
                    assertThat(c.moveToNext()).isFalse()
                }
            }
            // Todo lo que ya existía sigue como AVISO.
            assertThat(texts(db, "SELECT DISTINCT alarm FROM habits")).containsExactly("0")
            assertThat(texts(db, "SELECT title || '|' || due_time || '|' || alarm FROM tasks")).containsExactly("Llamar al banco|09:00|0")
            db.execSQL("UPDATE tasks SET alarm = 1")
            assertThat(texts(db, "SELECT alarm FROM tasks")).containsExactly("1")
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

    /** Primera columna de cada fila de [sql], como texto (o `null`). */
    private fun texts(db: androidx.sqlite.db.SupportSQLiteDatabase, sql: String): List<String?> = db.query(sql).use { c ->
        buildList { while (c.moveToNext()) add(if (c.isNull(0)) null else c.getString(0)) }
    }

    private companion object {
        const val TEST_DB = "migration-test.db"

        /** Revisiones vivas de la v6: con momento (con espacios), en blanco y sin momento. */
        val V6_REVIEWS = listOf(
            "'r2', '2026-12-05', '  Concierto en vivo  '",
            "'r3', '2026-12-06', '   '",
            "'r4', '2026-12-07', NULL",
            // Codex, hallazgo 12: un tabulador solo y un texto con salto de línea y tabulador.
            "'r5', '2026-12-08', char(9)",
            "'r6', '2026-12-09', ' Viaje' || char(10) || char(9) || 'a  Roma '",
        ).map { values ->
            "INSERT INTO morning_reviews (id, local_date, memorable_moment, profile_id, sleep_hours, created_at, " +
                "updated_at, server_revision, sync_status, is_deleted) VALUES ($values, 'p1', 7.0, 1, 1, NULL, 'PENDING', 0)"
        }

        const val PLAN_ROW =
            "INSERT INTO habit_day_plans (id, habit_id, local_date, start_time, clear_time, minutes, skipped, created_at, " +
                "updated_at, server_revision, sync_status, is_deleted) " +
                "VALUES ('pl1', 'h1', '2026-12-09', '07:00', 0, 30, 1, 1, 1, NULL, 'PENDING', 0)"

        val V4_ROWS = listOf(
            "INSERT INTO profiles (id, name, start_date, review_time, birth_date, life_horizon_years, remote_user_id, " +
                "created_at, updated_at, server_revision, sync_status, is_deleted) " +
                "VALUES ('p1', 'Neo', '2026-12-01', '07:30', '1995-06-15', 90, 'u1', 1, 2, 7, 'SYNCED', 0)",
            "INSERT INTO habits (id, profile_id, title, area, type, minutes, template_key, sort_order, created_on, " +
                "archived_on, created_at, updated_at, server_revision, sync_status, is_deleted) " +
                "VALUES ('h1', 'p1', 'Entrenar', 'BODY', 'NON_NEGOTIABLE', 45, 'body_train', 3, '2026-12-01', " +
                "'2026-12-07', 1, 3, 8, 'PENDING', 0)",
            "INSERT INTO habit_schedules (id, habit_id, effective_from, days_of_week, times_per_week, created_at, " +
                "updated_at, server_revision, sync_status, is_deleted) " +
                "VALUES ('s1', 'h1', '2026-12-01', 'MONDAY,FRIDAY', NULL, 1, 1, NULL, 'PENDING', 0)",
            "INSERT INTO habit_logs (id, habit_id, local_date, minutes, area_at_log, logged_from_review, created_at, " +
                "updated_at, server_revision, sync_status, is_deleted) " +
                "VALUES ('l1', 'h1', '2026-12-04', 30, 'MIND', 1, 4, 5, 9, 'SYNCED', 0)",
            "INSERT INTO morning_reviews (id, profile_id, local_date, sleep_hours, memorable_moment, created_at, " +
                "updated_at, server_revision, sync_status, is_deleted) " +
                "VALUES ('r1', 'p1', '2026-12-04', 7.5, 'Cena con amigos', 5, 6, NULL, 'PENDING', 1)",
        )

        /** Cada fila v4 tal cual tras migrar: `SELECT` y valores esperados como texto. */
        val V4_CHECKS = listOf(
            "SELECT id, name, start_date, review_time, birth_date, life_horizon_years, remote_user_id, created_at, " +
                "updated_at, server_revision, sync_status, is_deleted FROM profiles" to
                listOf("p1", "Neo", "2026-12-01", "07:30", "1995-06-15", "90", "u1", "1", "2", "7", "SYNCED", "0"),
            "SELECT id, profile_id, title, area, type, minutes, template_key, sort_order, created_on, archived_on, " +
                "created_at, updated_at, server_revision, sync_status, is_deleted FROM habits" to
                listOf(
                    "h1", "p1", "Entrenar", "BODY", "NON_NEGOTIABLE", "45", "body_train", "3", "2026-12-01", "2026-12-07",
                    "1", "3", "8", "PENDING", "0",
                ),
            "SELECT id, habit_id, effective_from, days_of_week, times_per_week, created_at, updated_at, " +
                "server_revision, sync_status, is_deleted FROM habit_schedules" to
                listOf("s1", "h1", "2026-12-01", "MONDAY,FRIDAY", null, "1", "1", null, "PENDING", "0"),
            "SELECT id, habit_id, local_date, minutes, area_at_log, logged_from_review, created_at, updated_at, " +
                "server_revision, sync_status, is_deleted FROM habit_logs" to
                listOf("l1", "h1", "2026-12-04", "30", "MIND", "1", "4", "5", "9", "SYNCED", "0"),
            "SELECT id, profile_id, local_date, sleep_hours, memorable_moment, created_at, updated_at, " +
                "server_revision, sync_status, is_deleted FROM morning_reviews" to
                listOf("r1", "p1", "2026-12-04", "7.5", "Cena con amigos", "5", "6", null, "PENDING", "1"),
        )
    }
}
