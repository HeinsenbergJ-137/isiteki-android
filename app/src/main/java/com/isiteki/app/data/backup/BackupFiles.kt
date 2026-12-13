package com.isiteki.app.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.domain.repository.BackupSummary
import com.isiteki.app.domain.rules.BackupManifest
import com.isiteki.app.domain.rules.BackupProblem
import com.isiteki.app.domain.rules.checkBackupManifest
import com.isiteki.app.domain.rules.parseBackupManifest
import java.io.File
import java.io.InputStream

// Los pasos de la copia que tocan archivos (D-046), separados del repositorio para probarlos con una
// base de prueba en el móvil (`BackupFilesTest`) sin acercarse nunca a la real.

/**
 * Copia la base de [database] a [target] en un solo archivo. La base y su WAL se copian dentro de una
 * transacción de escritura (nadie escribe mientras tanto) y después se juntan.
 */
internal fun snapshotDatabase(database: IsitekiDatabase, target: File) {
    PendingRestore.deleteWithSideFiles(target)
    val source = File(requireNotNull(database.openHelper.writableDatabase.path))
    val wal = File(source.path + "-wal")
    database.runInTransaction {
        source.copyTo(target, overwrite = true)
        if (wal.isFile) wal.copyTo(File(target.path + "-wal"), overwrite = true)
    }
    PendingRestore.consolidate(target)
}

/** Resultado de leer una copia: su resumen y su manifiesto, o por qué no vale. */
internal sealed interface Staged {
    data class Ok(val summary: BackupSummary, val manifest: BackupManifest) : Staged

    data class Rejected(val problem: BackupProblem) : Staged
}

/**
 * Lee la copia de [input] a la base [stagedName] (en la carpeta de bases de la app) y la valida: el
 * manifiesto, la versión del archivo, `PRAGMA integrity_check` y, al final, Room con las migraciones
 * reales y su comprobación de esquema. Si no vale, no deja nada.
 */
internal fun stageBackup(context: Context, input: InputStream, stagedName: String): Staged {
    val target = context.getDatabasePath(stagedName)
    PendingRestore.deleteWithSideFiles(target)
    target.parentFile?.mkdirs()
    val result = runCatching { stage(context, input, stagedName, target) }.getOrElse { Staged.Rejected(BackupProblem.CORRUPT) }
    if (result !is Staged.Ok) PendingRestore.deleteWithSideFiles(target)
    return result
}

private fun stage(context: Context, input: InputStream, stagedName: String, target: File): Staged {
    val text = when (val read = input.use { readBackupZip(it, target) }) {
        is ZipRead.Ok -> read.manifest
        ZipRead.NotBackup -> return Staged.Rejected(BackupProblem.NOT_BACKUP)
        ZipRead.Corrupt -> return Staged.Rejected(BackupProblem.CORRUPT)
    }
    val manifest = parseBackupManifest(text)
    checkBackupManifest(manifest, IsitekiDatabase.VERSION)?.let { return Staged.Rejected(it) }
    requireNotNull(manifest)
    // El archivo debe ser la base que dice el manifiesto, y estar sano, antes de dárselo a Room.
    val ok = SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
        db.version == manifest.schema && db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
    }
    if (!ok) return Staged.Rejected(BackupProblem.CORRUPT)
    // Room abre la copia con las migraciones reales y comprueba su esquema: si algo no cuadra, falla aquí.
    val room = IsitekiDatabase.build(context, stagedName)
    val summary = try {
        val db = room.openHelper.writableDatabase
        val name =
            db.query("SELECT name FROM profiles WHERE is_deleted = 0 LIMIT 1").use { if (it.moveToFirst()) it.getString(0) else null }
                ?: return Staged.Rejected(BackupProblem.EMPTY)
        BackupSummary(
            exportedOn = manifest.exportedOn,
            profileName = name,
            logs = count(db, "SELECT COUNT(*) FROM habit_logs WHERE is_deleted = 0"),
            tasks = count(db, "SELECT COUNT(*) FROM tasks WHERE is_deleted = 0"),
        )
    } finally {
        room.close()
    }
    PendingRestore.consolidate(target)
    return Staged.Ok(summary, manifest)
}

internal fun count(db: SupportSQLiteDatabase, sql: String): Int = db.query(sql).use { if (it.moveToFirst()) it.getInt(0) else 0 }
