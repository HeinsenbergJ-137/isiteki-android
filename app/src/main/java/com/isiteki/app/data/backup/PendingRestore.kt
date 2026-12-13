package com.isiteki.app.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.isiteki.app.data.local.IsitekiDatabase
import java.io.File

/**
 * Sustitución de la base real por una copia (D-046). La copia validada se deja como [READY_NAME] y se
 * coloca en el arranque del proceso, **antes** de que Room abra la base: así nunca hay una conexión
 * abierta sobre el archivo que se cambia. Renombrar es atómico; si el proceso muere a medias, el
 * siguiente arranque termina el trabajo.
 */
object PendingRestore {
    /** Copia leída y validada, a la espera de que el usuario confirme. */
    const val STAGED_NAME = "isiteki-restore.db"

    /** Copia confirmada: sustituye a la real en el próximo arranque. */
    const val READY_NAME = "isiteki-restore-ready.db"

    private val SIDE_FILES = listOf("-wal", "-shm", "-journal")

    /** Coloca la copia confirmada, si la hay. Se llama en `IsitekiApp.onCreate`, antes de abrir nada. */
    fun applyIfReady(context: Context, readyName: String = READY_NAME, realName: String = IsitekiDatabase.NAME): Boolean {
        val ready = context.getDatabasePath(readyName)
        if (!ready.isFile) return false
        val real = context.getDatabasePath(realName)
        // Sin estos, SQLite aplicaría el WAL de la base antigua sobre la copia.
        SIDE_FILES.forEach { File(real.path + it).delete() }
        real.delete()
        val moved = ready.renameTo(real)
        SIDE_FILES.forEach { File(ready.path + it).delete() }
        return moved
    }

    /** Borra una copia leída sin confirmar (y sus archivos auxiliares). */
    fun discardStaged(context: Context) = deleteWithSideFiles(context.getDatabasePath(STAGED_NAME))

    internal fun deleteWithSideFiles(file: File) {
        file.delete()
        SIDE_FILES.forEach { File(file.path + it).delete() }
    }

    /**
     * Deja [file] en un solo archivo: aplica su WAL (si lo hay al lado) y lo pasa al diario clásico,
     * para que se pueda copiar o renombrar sin perder nada.
     */
    internal fun consolidate(file: File) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.disableWriteAheadLogging()
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
        }
        SIDE_FILES.forEach { File(file.path + it).delete() }
    }
}
