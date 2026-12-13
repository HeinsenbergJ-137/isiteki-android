package com.isiteki.app.data.backup

import android.content.Context
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.preferences.PreferencesStore
import com.isiteki.app.domain.repository.BackupRepository
import com.isiteki.app.domain.repository.ExportResult
import com.isiteki.app.domain.repository.InspectResult
import com.isiteki.app.domain.rules.BACKUP_FORMAT
import com.isiteki.app.domain.rules.BackupManifest
import com.isiteki.app.domain.rules.BackupProblem
import com.isiteki.app.domain.rules.backupSettings
import com.isiteki.app.domain.rules.encodeBackupManifest
import com.isiteki.app.domain.time.DateProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Copia de los datos reales en un ZIP (D-046, O-014): la base de Room entera, en un solo archivo, y un
 * manifiesto con el esquema y los ajustes locales. Se guarda la base y no una exportación tabla a
 * tabla porque así viaja todo (también lo que añada la próxima versión) y restaurar pasa por las
 * mismas migraciones probadas que una actualización. Solo con los datos reales: el modo prueba no
 * exporta ni restaura (lo impide la pantalla, D-019).
 */
class FileBackupRepository(
    context: Context,
    private val database: IsitekiDatabase,
    private val preferences: PreferencesStore,
    private val dates: DateProvider,
    private val appVersion: String,
) : BackupRepository {
    private val appContext = context.applicationContext
    private val work = File(appContext.cacheDir, "backup")
    private val lock = Mutex()

    /** Solo la base real se exporta o se sustituye (D-019). */
    private fun requireReal() = check(database.openHelper.databaseName == IsitekiDatabase.NAME) {
        "La copia solo trabaja con los datos reales"
    }

    /** Manifiesto de la copia preparada (la que espera confirmación). */
    private var staged: BackupManifest? = null

    override suspend fun export(target: String): ExportResult = lock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                requireReal()
                if (count(database.openHelper.readableDatabase, PROFILES) == 0) return@runCatching ExportResult.Nothing
                work.mkdirs()
                val snapshot = File(work, "export.db")
                snapshotDatabase(database, snapshot)
                val settings = backupSettings(preferences.backupSettings())
                val manifest = BackupManifest(BACKUP_FORMAT, IsitekiDatabase.VERSION, dates.currentDate(), appVersion, settings)
                val out = appContext.contentResolver.openOutputStream(target.toUri(), "wt") ?: return@runCatching ExportResult.Failed
                out.use { writeBackupZip(it, encodeBackupManifest(manifest), snapshot) }
                PendingRestore.deleteWithSideFiles(snapshot)
                ExportResult.Ok
            }.getOrDefault(ExportResult.Failed).also { if (it == ExportResult.Failed) deleteIfEmpty(target) }
        }
    }

    /**
     * Si la copia falló, no se deja un archivo vacío en la carpeta del usuario; uno con contenido (que
     * pudo elegir para sobrescribir) no se toca.
     */
    private fun deleteIfEmpty(target: String) {
        val uri = target.toUri()
        val size = runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
            }
        }.getOrNull()
        if (size == 0L) runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, uri) }
    }

    override suspend fun hasData(): Boolean = withContext(Dispatchers.IO) {
        runCatching { count(database.openHelper.readableDatabase, PROFILES) > 0 }.getOrDefault(false)
    }

    override suspend fun inspect(source: String): InspectResult = lock.withLock {
        withContext(Dispatchers.IO) {
            staged = null
            val result = runCatching {
                requireReal()
                val input =
                    appContext.contentResolver.openInputStream(source.toUri())
                        ?: return@runCatching Staged.Rejected(BackupProblem.NOT_BACKUP)
                stageBackup(appContext, input, PendingRestore.STAGED_NAME)
            }.getOrElse { Staged.Rejected(BackupProblem.CORRUPT) }
            when (result) {
                is Staged.Ok -> InspectResult.Ok(result.summary).also { staged = result.manifest }
                is Staged.Rejected -> InspectResult.Rejected(result.problem)
            }
        }
    }

    override suspend fun confirmRestore(): Boolean = lock.withLock {
        val manifest = staged ?: return@withLock false
        withContext(Dispatchers.IO) {
            val from = appContext.getDatabasePath(PendingRestore.STAGED_NAME)
            val to = appContext.getDatabasePath(PendingRestore.READY_NAME)
            staged = null
            if (!from.isFile) return@withContext false
            PendingRestore.deleteWithSideFiles(to)
            // Primero el manifiesto (con los ajustes); renombrar es el punto sin vuelta. El cursor, los
            // ajustes y la base se colocan en el arranque, antes de abrir Room (PendingRestore).
            PendingRestore.writeManifest(appContext, encodeBackupManifest(manifest))
            from.renameTo(to)
        }
    }

    override suspend fun discardRestore() = lock.withLock {
        staged = null
        withContext(Dispatchers.IO) { PendingRestore.discardStaged(appContext) }
    }

    private companion object {
        const val PROFILES = "SELECT COUNT(*) FROM profiles WHERE is_deleted = 0"
    }
}
