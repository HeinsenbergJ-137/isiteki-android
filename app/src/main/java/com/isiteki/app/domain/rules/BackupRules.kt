package com.isiteki.app.domain.rules

import com.isiteki.app.domain.repository.LocalSettings
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Copia de todos los datos (D-046, O-014). La copia es un ZIP con dos entradas: la base de Room tal cual
// (un solo archivo, sin WAL) y este manifiesto de texto con la versión del esquema y los ajustes locales.
// Restaurar abre la base con las migraciones reales, así que una copia de una versión anterior sirve.

/** Formato del manifiesto: sube solo si cambia su forma, no con cada versión de Room. */
const val BACKUP_FORMAT = 1

/** Marca que dice que el archivo es una copia de Isiteki. */
const val BACKUP_APP = "isiteki"

/** Versión de esquema más antigua con migración real (`MIGRATION_2_3`, D-021). */
const val BACKUP_MIN_SCHEMA = 2

/** Nombre de las dos entradas del ZIP. */
const val BACKUP_MANIFEST_ENTRY = "manifest.txt"
const val BACKUP_DATABASE_ENTRY = "isiteki.db"

/** Topes al leer una copia: un ZIP manipulado no llena el móvil. */
const val BACKUP_MAX_MANIFEST_BYTES = 64 * 1024L
const val BACKUP_MAX_DATABASE_BYTES = 256 * 1024 * 1024L

/** Entradas que se leen como mucho: una copia tiene dos; más de este tope es un archivo manipulado. */
const val BACKUP_MAX_ENTRIES = 16

/** Tipo MIME con el que se guarda la copia (un ZIP). */
const val BACKUP_MIME = "application/zip"

/** Nombre que se propone al exportar: `isiteki-2026-12-13.zip`. */
fun backupFileName(today: LocalDate): String = "isiteki-$today.zip"

/** Lo que dice el manifiesto de una copia. [settings]: los ajustes locales, por clave (ver [backupSettings]). */
data class BackupManifest(
    val format: Int,
    val schema: Int,
    val exportedOn: LocalDate?,
    val appVersion: String,
    val settings: Map<String, String>,
)

/** Por qué no se puede usar una copia. */
enum class BackupProblem {
    /** No es una copia de Isiteki (otro ZIP u otro archivo). */
    NOT_BACKUP,

    /** Viene de una versión de la app más nueva que esta: hay que actualizar antes. */
    TOO_NEW,

    /** Viene de una base anterior a las migraciones reales. */
    TOO_OLD,

    /** El archivo está dañado o incompleto. */
    CORRUPT,

    /** La copia no tiene perfil: no hay nada que restaurar. */
    EMPTY,
}

/** Línea que ve el usuario para cada problema: corta, seca y con la siguiente acción. */
fun backupProblemLine(problem: BackupProblem): String = when (problem) {
    BackupProblem.NOT_BACKUP -> "Ese archivo no es una copia de Isiteki."
    BackupProblem.TOO_NEW -> "La copia es de una versión más nueva. Actualiza la app y vuelve a intentarlo."
    BackupProblem.TOO_OLD -> "La copia es de una versión demasiado antigua."
    BackupProblem.CORRUPT -> "La copia está dañada. Exporta otra."
    BackupProblem.EMPTY -> "La copia no tiene datos."
}

private const val KEY_APP = "app"
private const val KEY_FORMAT = "format"
private const val KEY_SCHEMA = "schema"
private const val KEY_EXPORTED = "exported"
private const val KEY_VERSION = "version"
private const val SETTING_PREFIX = "setting."

/** El manifiesto en texto: una línea `clave=valor` por dato, con `\`, saltos de línea y retornos escapados. */
fun encodeBackupManifest(manifest: BackupManifest): String = buildString {
    fun line(key: String, value: String) = append(key).append('=').append(escape(value)).append('\n')
    line(KEY_APP, BACKUP_APP)
    line(KEY_FORMAT, manifest.format.toString())
    line(KEY_SCHEMA, manifest.schema.toString())
    manifest.exportedOn?.let { line(KEY_EXPORTED, it.toString()) }
    line(KEY_VERSION, manifest.appVersion)
    manifest.settings.toSortedMap().forEach { (key, value) -> line(SETTING_PREFIX + key, value) }
}

/** Lee un manifiesto; `null` si no es de Isiteki o le falta el formato o el esquema. */
fun parseBackupManifest(text: String): BackupManifest? {
    val values = text.lineSequence()
        .filter { '=' in it }
        .associate { it.substringBefore('=') to unescape(it.substringAfter('=')) }
    if (values[KEY_APP] != BACKUP_APP) return null
    val format = values[KEY_FORMAT]?.toIntOrNull() ?: return null
    val schema = values[KEY_SCHEMA]?.toIntOrNull() ?: return null
    return BackupManifest(
        format = format,
        schema = schema,
        exportedOn = values[KEY_EXPORTED]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        appVersion = values[KEY_VERSION].orEmpty(),
        settings = values.filterKeys { it.startsWith(SETTING_PREFIX) }.mapKeys { it.key.removePrefix(SETTING_PREFIX) },
    )
}

/**
 * Si una copia con [manifest] se puede restaurar en una app con el esquema [currentSchema]: `null` si
 * sí; si no, por qué. Un esquema anterior vale (Room aplica las migraciones reales al abrirla).
 */
fun checkBackupManifest(manifest: BackupManifest?, currentSchema: Int): BackupProblem? = when {
    manifest == null -> BackupProblem.NOT_BACKUP
    manifest.format > BACKUP_FORMAT -> BackupProblem.TOO_NEW
    manifest.format < 1 -> BackupProblem.NOT_BACKUP
    manifest.schema > currentSchema -> BackupProblem.TOO_NEW
    manifest.schema < BACKUP_MIN_SCHEMA -> BackupProblem.TOO_OLD
    else -> null
}

private fun escape(value: String): String = buildString {
    value.forEach { c ->
        when (c) {
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            else -> append(c)
        }
    }
}

private fun unescape(value: String): String = buildString {
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '\\' && i + 1 < value.length) {
            when (value[i + 1]) {
                'n' -> append('\n')
                'r' -> append('\r')
                else -> append(value[i + 1])
            }
            i += 2
        } else {
            append(c)
            i++
        }
    }
}

// ---- Ajustes locales ----

/**
 * Ajustes locales que viajan en la copia. No viajan: la fecha simulada, el borrador del onboarding,
 * la sesión de enfoque ni nada del modo prueba (D-019).
 */
data class BackupSettings(val settings: LocalSettings, val notificationsEnabled: Boolean)

private const val S_HARD = "hard_mode"
private const val S_HINT = "edit_hint_seen"
private const val S_FULL_DAY = "full_day_celebrated_on"
private const val S_MORNING = "morning_reminder"
private const val S_EVENING = "evening_reminder"
private const val S_EVENING_TIME = "evening_time"
private const val S_SOUNDS = "sounds_enabled"
private const val S_ALARMS = "habit_alarms_enabled"
private const val S_PLANNED = "planned_dates"
private const val S_LOW_MOOD = "low_mood_dismissed_weeks"
private const val S_GRID = "month_habits_grid"
private const val S_NOTIFICATIONS = "notifications_enabled"

/** Los ajustes en texto, por clave. Los conjuntos van separados por comas (ni fechas ni ids las llevan). */
fun backupSettings(value: BackupSettings): Map<String, String> {
    val s = value.settings
    return buildMap {
        put(S_HARD, s.hardMode.toString())
        put(S_HINT, s.editHintSeen.toString())
        s.fullDayCelebratedOn?.let { put(S_FULL_DAY, it.toString()) }
        put(S_MORNING, s.morningReminder.toString())
        put(S_EVENING, s.eveningReminder.toString())
        put(S_EVENING_TIME, s.eveningTime.toString())
        put(S_SOUNDS, s.soundsEnabled.toString())
        put(S_ALARMS, s.habitAlarmsEnabled.toString())
        put(S_PLANNED, s.plannedDates.sorted().joinToString(","))
        put(S_LOW_MOOD, s.lowMoodDismissed.map { "${it.profileId}|${it.weekStart}" }.sorted().joinToString(","))
        put(S_GRID, s.habitsGrid.toString())
        put(S_NOTIFICATIONS, value.notificationsEnabled.toString())
    }
}

/** Los ajustes de una copia; lo que falta o no se entiende queda en su valor por defecto. */
fun restoredSettings(map: Map<String, String>): BackupSettings {
    val d = LocalSettings()
    fun flag(key: String, default: Boolean) = map[key]?.toBooleanStrictOrNull() ?: default
    fun list(key: String) = map[key].orEmpty().split(',').filter { it.isNotBlank() }
    return BackupSettings(
        settings = LocalSettings(
            hardMode = flag(S_HARD, d.hardMode),
            editHintSeen = flag(S_HINT, d.editHintSeen),
            fullDayCelebratedOn = map[S_FULL_DAY]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            morningReminder = flag(S_MORNING, d.morningReminder),
            eveningReminder = flag(S_EVENING, d.eveningReminder),
            eveningTime = map[S_EVENING_TIME]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: d.eveningTime,
            soundsEnabled = flag(S_SOUNDS, d.soundsEnabled),
            habitAlarmsEnabled = flag(S_ALARMS, d.habitAlarmsEnabled),
            plannedDates = list(S_PLANNED).mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet(),
            lowMoodDismissed = list(S_LOW_MOOD).mapNotNull { entry ->
                val week = runCatching { LocalDate.parse(entry.substringAfterLast('|')) }.getOrNull()
                week?.takeIf { '|' in entry }?.let { LowMoodDismissal(entry.substringBeforeLast('|'), it) }
            }.toSet(),
            habitsGrid = flag(S_GRID, d.habitsGrid),
        ),
        notificationsEnabled = flag(S_NOTIFICATIONS, true),
    )
}
