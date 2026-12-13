package com.isiteki.app.data.backup

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.preferences.PreferencesStore
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.BackupRepository
import com.isiteki.app.domain.repository.ExportResult
import com.isiteki.app.domain.repository.InspectResult
import com.isiteki.app.domain.rules.BACKUP_FORMAT
import com.isiteki.app.domain.rules.BackupManifest
import com.isiteki.app.domain.rules.BackupProblem
import com.isiteki.app.domain.rules.backupSettings
import com.isiteki.app.domain.rules.encodeBackupManifest
import com.isiteki.app.domain.rules.restoredSettings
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
    private val account: AccountRepository,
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
                if (count(database.openHelper.readableDatabase, "SELECT COUNT(*) FROM profiles WHERE is_deleted = 0") == 0) {
                    return@runCatching ExportResult.Nothing
                }
                work.mkdirs()
                val snapshot = File(work, "export.db")
                snapshotDatabase(database, snapshot)
                val settings = backupSettings(preferences.backupSettings())
                val manifest = BackupManifest(BACKUP_FORMAT, IsitekiDatabase.VERSION, dates.currentDate(), appVersion, settings)
                val out = appContext.contentResolver.openOutputStream(target.toUri(), "wt") ?: return@runCatching ExportResult.Failed
                out.use { writeBackupZip(it, encodeBackupManifest(manifest), snapshot) }
                PendingRestore.deleteWithSideFiles(snapshot)
                ExportResult.Ok
            }.getOrDefault(ExportResult.Failed).also { if (it != ExportResult.Ok) deleteDocument(target) }
        }
    }

    /** Sin copia, no se deja un archivo vacío en la carpeta que eligió el usuario. */
    private fun deleteDocument(target: String) {
        runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, target.toUri()) }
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
            // Renombrar es el punto sin vuelta: desde aquí, el próximo arranque coloca la copia.
            if (!from.renameTo(to)) return@withContext false
            preferences.restoreBackupSettings(restoredSettings(manifest.settings))
            // Las tareas de la copia pueden ser más viejas que el cursor: se vuelve a bajar todo (D-044).
            account.setSyncCursor(0)
            true
        }
    }

    override suspend fun discardRestore() = lock.withLock {
        staged = null
        withContext(Dispatchers.IO) { PendingRestore.discardStaged(appContext) }
    }
}
