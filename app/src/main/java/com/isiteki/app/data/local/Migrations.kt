package com.isiteki.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Migraciones de Room (ARCHITECTURE.md §5.1). Cada subida de `IsitekiDatabase.VERSION` añade aquí
// su migración (o una AutoMigration en @Database si el cambio es solo aditivo) y su caso en
// `MigrationTest`. Una migración publicada no se edita: se corrige con otra. No hay ningún borrado
// automático: una versión sin migración hace fallar la apertura (D-012, D-021).

/**
 * v2 → v3 (D-021, sustituye a D-017): la v2 solo tenía datos de prueba con XP y áreas antiguas, sin
 * equivalencia con los minutos y las áreas nuevas. Se vacían y recrean las 5 tablas con el esquema
 * de la v3 (copiado de `schemas/.../3.json`). Es explícita: nada se borra sin que esté escrito aquí.
 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Hijas antes que padres, por las claves foráneas.
        listOf("habit_logs", "habit_schedules", "morning_reviews", "habits", "profiles")
            .forEach { db.execSQL("DROP TABLE IF EXISTS `$it`") }
        V3_SCHEMA.forEach(db::execSQL)
    }
}

/** Esquema completo de la v3, tal cual lo exportó Room. Solo lo usa [MIGRATION_2_3]. */
private val V3_SCHEMA = listOf(
    "CREATE TABLE IF NOT EXISTS `profiles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `start_date` TEXT NOT NULL, `review_time` TEXT NOT NULL, `birth_date` TEXT NOT NULL, `life_horizon_years` INTEGER NOT NULL, `remote_user_id` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `server_revision` INTEGER, `sync_status` TEXT NOT NULL, `is_deleted` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_profiles_sync_status` ON `profiles` (`sync_status`)",
    "CREATE TABLE IF NOT EXISTS `habits` (`id` TEXT NOT NULL, `profile_id` TEXT NOT NULL, `title` TEXT NOT NULL, `area` TEXT NOT NULL, `type` TEXT NOT NULL, `minutes` INTEGER NOT NULL, `template_key` TEXT, `sort_order` INTEGER NOT NULL, `created_on` TEXT NOT NULL, `archived_on` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `server_revision` INTEGER, `sync_status` TEXT NOT NULL, `is_deleted` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profile_id`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE INDEX IF NOT EXISTS `index_habits_profile_id` ON `habits` (`profile_id`)",
    "CREATE INDEX IF NOT EXISTS `index_habits_sync_status` ON `habits` (`sync_status`)",
    "CREATE TABLE IF NOT EXISTS `habit_schedules` (`id` TEXT NOT NULL, `habit_id` TEXT NOT NULL, `effective_from` TEXT NOT NULL, `days_of_week` TEXT NOT NULL, `times_per_week` INTEGER, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `server_revision` INTEGER, `sync_status` TEXT NOT NULL, `is_deleted` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`habit_id`) REFERENCES `habits`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_habit_schedules_habit_id_effective_from` ON `habit_schedules` (`habit_id`, `effective_from`)",
    "CREATE INDEX IF NOT EXISTS `index_habit_schedules_sync_status` ON `habit_schedules` (`sync_status`)",
    "CREATE TABLE IF NOT EXISTS `habit_logs` (`id` TEXT NOT NULL, `habit_id` TEXT NOT NULL, `local_date` TEXT NOT NULL, `minutes` INTEGER NOT NULL, `area_at_log` TEXT NOT NULL, `logged_from_review` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `server_revision` INTEGER, `sync_status` TEXT NOT NULL, `is_deleted` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`habit_id`) REFERENCES `habits`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_habit_logs_habit_id_local_date` ON `habit_logs` (`habit_id`, `local_date`)",
    "CREATE INDEX IF NOT EXISTS `index_habit_logs_local_date` ON `habit_logs` (`local_date`)",
    "CREATE INDEX IF NOT EXISTS `index_habit_logs_sync_status` ON `habit_logs` (`sync_status`)",
    "CREATE TABLE IF NOT EXISTS `morning_reviews` (`id` TEXT NOT NULL, `profile_id` TEXT NOT NULL, `local_date` TEXT NOT NULL, `sleep_hours` REAL, `memorable_moment` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `server_revision` INTEGER, `sync_status` TEXT NOT NULL, `is_deleted` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profile_id`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_morning_reviews_profile_id_local_date` ON `morning_reviews` (`profile_id`, `local_date`)",
    "CREATE INDEX IF NOT EXISTS `index_morning_reviews_sync_status` ON `morning_reviews` (`sync_status`)",
)

/**
 * v3 → v4 (D-019): la fecha de nacimiento pasa a ser opcional. SQLite no cambia la nulabilidad de
 * una columna: se recrea `profiles` copiando todas las filas, como hace Room en sus AutoMigration.
 */
val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `_new_profiles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `start_date` TEXT NOT NULL, `review_time` TEXT NOT NULL, `birth_date` TEXT, `life_horizon_years` INTEGER NOT NULL, `remote_user_id` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `server_revision` INTEGER, `sync_status` TEXT NOT NULL, `is_deleted` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "INSERT INTO `_new_profiles` (`id`, `name`, `start_date`, `review_time`, `birth_date`, `life_horizon_years`, `remote_user_id`, `created_at`, `updated_at`, `server_revision`, `sync_status`, `is_deleted`) SELECT `id`, `name`, `start_date`, `review_time`, `birth_date`, `life_horizon_years`, `remote_user_id`, `created_at`, `updated_at`, `server_revision`, `sync_status`, `is_deleted` FROM `profiles`",
        )
        db.execSQL("DROP TABLE `profiles`")
        db.execSQL("ALTER TABLE `_new_profiles` RENAME TO `profiles`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_profiles_sync_status` ON `profiles` (`sync_status`)")
    }
}

/**
 * v4 → v5 (Fase 4, D-025): tabla local `future_self` para las frases del yo futuro y sus metas.
 * Sin columnas de sync: nunca se suben (D-024, punto 4). No toca ninguna otra tabla.
 */
val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `future_self` (`area` TEXT NOT NULL, `phrase` TEXT NOT NULL, `goal_hours` INTEGER NOT NULL, PRIMARY KEY(`area`))",
        )
    }
}

/**
 * v5 → v6 (Fase 5, D-028): hora por defecto del hábito (`habits.start_time`, nula: los hábitos
 * existentes quedan sin hora) y tabla `habit_day_plans` para el plan de un día, con columnas de sync.
 * Solo añade: ninguna fila existente cambia.
 */
val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `start_time` TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `habit_day_plans` (`id` TEXT NOT NULL, `habit_id` TEXT NOT NULL, `local_date` TEXT NOT NULL, `start_time` TEXT, `clear_time` INTEGER NOT NULL, `minutes` INTEGER, `skipped` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `server_revision` INTEGER, `sync_status` TEXT NOT NULL, `is_deleted` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`habit_id`) REFERENCES `habits`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_habit_day_plans_habit_id_local_date` ON `habit_day_plans` (`habit_id`, `local_date`)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_habit_day_plans_sync_status` ON `habit_day_plans` (`sync_status`)")
    }
}

/**
 * v6 → v7 (Fase 6, D-031):
 * 1. Cambio pendiente de «Prepara el mes» en `habits` (`pending_*`, nulas y `pending_clear_time` a 0:
 *    ningún hábito tiene uno). Solo los campos cambiados; se resuelve por fecha, nunca se aplica.
 * 2. Tablas **locales** `month_plans` y `day_notes`, sin columnas de sync (D-023).
 * 3. Copia a `day_notes` cada `memorable_moment` de una revisión viva, en su mismo día (`local_date` =
 *    día revisado), normalizado como lo escribe la app (espacios, tabuladores y saltos colapsados a
 *    un espacio y sin bordes); si queda vacío no se copia. La columna antigua se conserva, pero deja
 *    de usarse.
 * Ninguna fila existente cambia.
 */
val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val pending = listOf(
            "`pending_from` TEXT",
            "`pending_title` TEXT",
            "`pending_area` TEXT",
            "`pending_type` TEXT",
            "`pending_minutes` INTEGER",
            "`pending_start_time` TEXT",
            "`pending_clear_time` INTEGER NOT NULL DEFAULT 0",
        )
        pending.forEach { db.execSQL("ALTER TABLE `habits` ADD COLUMN $it") }
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `month_plans` (`month` TEXT NOT NULL, `mantra` TEXT, `goal_1` TEXT, `goal_2` TEXT, `goal_3` TEXT, `goal_1_done` INTEGER NOT NULL, `goal_2_done` INTEGER NOT NULL, `goal_3_done` INTEGER NOT NULL, `prepared_at` INTEGER, PRIMARY KEY(`month`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `day_notes` (`local_date` TEXT NOT NULL, `best_of_day` TEXT NOT NULL, PRIMARY KEY(`local_date`))",
        )
        copyBestOfDay(db)
    }

    /**
     * Una revisión por perfil y día: con un solo perfil no hay choques; si los hubiera, gana la más
     * reciente por `updated_at` (la primera que se inserta). La normalización está congelada aquí: no
     * depende de cómo normalice la app en el futuro.
     */
    private fun copyBestOfDay(db: SupportSQLiteDatabase) {
        val sql = "SELECT `local_date`, `memorable_moment` FROM `morning_reviews` " +
            "WHERE `is_deleted` = 0 AND `memorable_moment` IS NOT NULL ORDER BY `updated_at` DESC"
        db.query(sql).use { rows ->
            while (rows.moveToNext()) {
                val text = rows.getString(1).replace(Regex("\\s+"), " ").trim()
                if (text.isNotEmpty()) {
                    db.execSQL(
                        "INSERT OR IGNORE INTO `day_notes` (`local_date`, `best_of_day`) VALUES (?, ?)",
                        arrayOf<Any?>(rows.getString(0), text),
                    )
                }
            }
        }
    }
}

/**
 * v7 → v8 (Fase 8):
 * 1. `morning_reviews.mood` (D-035), nula: las revisiones anteriores quedan sin ánimo. Privada.
 * 2. Tabla **local** `milestones` (D-034), sin columnas de sync, vacía. Los hitos ya alcanzados no se
 *    siembran aquí (hacen falta las reglas de `domain`): los guarda `MilestoneLedger` en la primera
 *    comprobación o escritura de progreso, ya celebrados y sin mostrarse.
 * 3. Tabla **local** `milestone_seeds` (D-034), vacía: perfiles ya sembrados, escrita en la misma
 *    transacción que sus hitos.
 * Ninguna fila existente cambia.
 */
val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `morning_reviews` ADD COLUMN `mood` INTEGER")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `milestones` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `value` INTEGER NOT NULL, `area` TEXT, `achieved_on` TEXT NOT NULL, `celebrated` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS `milestone_seeds` (`profile_id` TEXT NOT NULL, PRIMARY KEY(`profile_id`))")
    }
}

/**
 * v8 → v9 (Fase 8.2, D-039):
 * 1. `month_plans`: reflexión del mes (`reflection_focus`, `reflection_energy`, `reflection_progress`)
 *    y hábito protagonista (`lead_habit_id`), todas nulas: los meses ya guardados quedan sin ellas.
 * 2. Tabla **local** `life_marks` (fechas marcadas en VIDA), sin columnas de sync, vacía.
 * Ninguna fila existente cambia.
 */
val MIGRATION_8_9: Migration = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `month_plans` ADD COLUMN `reflection_focus` INTEGER")
        db.execSQL("ALTER TABLE `month_plans` ADD COLUMN `reflection_energy` INTEGER")
        db.execSQL("ALTER TABLE `month_plans` ADD COLUMN `reflection_progress` INTEGER")
        db.execSQL("ALTER TABLE `month_plans` ADD COLUMN `lead_habit_id` TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `life_marks` (`id` TEXT NOT NULL, `profile_id` TEXT NOT NULL, `date` TEXT NOT NULL, `label` TEXT NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
    }
}

/**
 * v9 → v10 (Fase 9, D-041): tabla `tasks` (tareas sueltas e inbox), vacía, con las columnas de sync
 * de las tablas sincronizables y sus dos índices. Ninguna fila existente cambia.
 */
val MIGRATION_9_10: Migration = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `tasks` (`id` TEXT NOT NULL, `profile_id` TEXT NOT NULL, `title` TEXT NOT NULL, `created_on` TEXT NOT NULL, `due_date` TEXT, `due_time` TEXT, `completed_on` TEXT, `completed_at` INTEGER, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `server_revision` INTEGER, `sync_status` TEXT NOT NULL, `is_deleted` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`profile_id`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_profile_id` ON `tasks` (`profile_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_sync_status` ON `tasks` (`sync_status`)")
    }
}

/**
 * v10 → v11 (D-042, Fase 10): columna `alarm` en `habits` y en `tasks`, `0` en todas las filas que ya
 * existen. Ningún aviso cambia hasta que el usuario elige `ALARMA`.
 */
val MIGRATION_10_11: Migration = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `habits` ADD COLUMN `alarm` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `alarm` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Todas las migraciones manuales, en orden de versión. */
val ALL_MIGRATIONS: Array<Migration> =
    arrayOf(
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
        MIGRATION_9_10,
        MIGRATION_10_11,
    )
