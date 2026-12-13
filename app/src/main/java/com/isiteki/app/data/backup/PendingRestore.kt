package com.isiteki.app.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.preferences.PreferencesStore
import com.isiteki.app.data.preferences.isitekiDataStore
import com.isiteki.app.data.remote.SupabaseAccount
import com.isiteki.app.domain.rules.parseBackupManifest
import com.isiteki.app.domain.rules.restoredSettings
import java.io.File
import kotlinx.coroutines.runBlocking

/**
 * Sustitución de la base real por una copia (D-046). Confirmar deja la copia como [READY_NAME] y su
 * manifiesto al lado; todo lo demás pasa en el arranque del proceso, **antes** de que Room abra la
 * base y antes de crear la cuenta: así nunca hay una conexión abierta sobre el archivo que se cambia
 * ni una pasada de sincronización del proceso anterior que escriba después. Cada paso se puede repetir:
 * si el proceso muere a medias, el siguiente arranque termina el trabajo.
 */
object PendingRestore {
    private const val TAG = "PendingRestore"

    /** Copia leída y validada, a la espera de que el usuario confirme. */
    const val STAGED_NAME = "isiteki-restore.db"

    /** Copia confirmada: sustituye a la real en el próximo arranque. */
    const val READY_NAME = "isiteki-restore-ready.db"

    /** La base real, apartada mientras se coloca la copia; se borra solo si todo salió bien. */
    private const val ASIDE_NAME = "isiteki-before-restore.db"

    /** Manifiesto de la copia lista (con sus ajustes), junto a ella. */
    private const val MANIFEST_SUFFIX = ".manifest"

    private val SIDE_FILES = listOf("-wal", "-shm", "-journal")

    /**
     * Coloca la copia confirmada, si la hay: reinicia el cursor de tareas, pone los ajustes de la copia
     * y cambia la base. Sin copia lista, limpia lo que quedara de una lectura sin confirmar. Se llama en
     * `IsitekiApp.onCreate`, antes de abrir nada.
     */
    fun applyIfReady(
        context: Context,
        readyName: String = READY_NAME,
        realName: String = IsitekiDatabase.NAME,
        asideName: String = ASIDE_NAME,
    ): Boolean {
        val ready = context.getDatabasePath(readyName)
        val manifest = File(ready.path + MANIFEST_SUFFIX)
        if (!ready.isFile) {
            // Una copia leída y nunca confirmada, o el manifiesto de una ya colocada: sobran.
            deleteWithSideFiles(context.getDatabasePath(STAGED_NAME))
            manifest.delete()
            return false
        }
        // Las tareas de la copia pueden ser más viejas que el cursor: se vuelve a bajar todo (D-044).
        if (readyName == READY_NAME) SupabaseAccount.resetSyncCursor(context)
        if (manifest.isFile && readyName == READY_NAME) applySettings(context, manifest)
        val moved = swap(ready, context.getDatabasePath(realName), context.getDatabasePath(asideName))
        if (moved) manifest.delete()
        return moved
    }

    /** Los ajustes del manifiesto, de una vez (es idempotente: repetirlo da lo mismo). */
    private fun applySettings(context: Context, manifest: File) {
        val parsed = parseBackupManifest(manifest.readText()) ?: return
        runBlocking { PreferencesStore(context.isitekiDataStore).restoreBackupSettings(restoredSettings(parsed.settings)) }
    }

    /**
     * Pone [ready] en lugar de [real]. La base real y sus archivos auxiliares se apartan primero (sin
     * su WAL, SQLite lo aplicaría sobre la copia) y solo se borran si la copia quedó en su sitio; si
     * algo falla, vuelven a su sitio y no se borra nada.
     */
    internal fun swap(ready: File, real: File, aside: File): Boolean {
        deleteWithSideFiles(aside)
        val moved = (listOf("") + SIDE_FILES).filter { File(real.path + it).exists() }
        val asideOk = moved.all { File(real.path + it).renameTo(File(aside.path + it)) }
        if (asideOk && ready.renameTo(real)) {
            SIDE_FILES.forEach { File(ready.path + it).delete() }
            deleteWithSideFiles(aside)
            Log.i(TAG, "Copia colocada")
            return true
        }
        moved.forEach { suffix -> File(aside.path + suffix).takeIf { it.exists() }?.renameTo(File(real.path + suffix)) }
        Log.e(TAG, "No se pudo colocar la copia; la base actual sigue en su sitio")
        return false
    }

    /** Guarda el manifiesto junto a la copia lista; se escribe antes de que la copia esté lista. */
    internal fun writeManifest(context: Context, text: String) {
        File(context.getDatabasePath(READY_NAME).path + MANIFEST_SUFFIX).writeText(text)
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
