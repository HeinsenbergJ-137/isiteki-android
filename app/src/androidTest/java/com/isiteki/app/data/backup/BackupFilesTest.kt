package com.isiteki.app.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.local.ProfileEntity
import com.isiteki.app.data.local.SyncColumns
import com.isiteki.app.domain.rules.BACKUP_FORMAT
import com.isiteki.app.domain.rules.BackupManifest
import com.isiteki.app.domain.rules.BackupProblem
import com.isiteki.app.domain.rules.encodeBackupManifest
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Copia de los datos (D-046, O-014) con Room y SQLite reales, siempre con bases de prueba: ni el
 * repositorio ni la base real de la app se tocan. Ida y vuelta completa: instantánea con WAL, ZIP,
 * validación con Room y sustitución en el arranque.
 */
// Nombres con guiones bajos: DEX no admite espacios en nombres de métodos por debajo de API 30.
@RunWith(AndroidJUnit4::class)
class BackupFilesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val names = listOf(SOURCE, STAGED, TARGET, ASIDE)

    @After
    fun cleanUp() = names.forEach { context.deleteDatabase(it) }

    private fun source(): IsitekiDatabase {
        names.forEach { context.deleteDatabase(it) }
        return IsitekiDatabase.build(context, SOURCE)
    }

    private fun profile(name: String) =
        ProfileEntity("perfil-1", name, LocalDate(2026, 12, 1), LocalTime(8, 0), LocalDate(1995, 5, 5), 80, sync = SyncColumns.new(1L))

    private fun zip(db: IsitekiDatabase, schema: Int = IsitekiDatabase.VERSION): ByteArray {
        val snapshot = File(context.cacheDir, "backup-test-snapshot.db")
        snapshotDatabase(db, snapshot)
        val manifest = BackupManifest(BACKUP_FORMAT, schema, LocalDate(2026, 12, 13), "test", mapOf("hard_mode" to "false"))
        return ByteArrayOutputStream().also { writeBackupZip(it, encodeBackupManifest(manifest), snapshot) }.toByteArray()
            .also { PendingRestore.deleteWithSideFiles(snapshot) }
    }

    @Test
    fun ida_y_vuelta_con_lo_que_aun_esta_en_el_wal() = runBlocking {
        val db = source()
        // Recién escrito: está en el WAL, no en el archivo principal.
        db.profileDao().insert(profile("Ana"))
        val bytes = zip(db)
        db.close()

        val staged = stageBackup(context, ByteArrayInputStream(bytes), STAGED)
        assertThat(staged).isInstanceOf(Staged.Ok::class.java)
        assertThat((staged as Staged.Ok).summary.profileName).isEqualTo("Ana")
        assertThat(staged.manifest.settings).containsEntry("hard_mode", "false")

        // El arranque coloca la copia en lugar de la base de destino.
        IsitekiDatabase.build(context, TARGET).apply {
            profileDao().insert(profile("Otra"))
            close()
        }
        assertThat(PendingRestore.applyIfReady(context, readyName = STAGED, realName = TARGET, asideName = ASIDE)).isTrue()
        val restored = IsitekiDatabase.build(context, TARGET)
        assertThat(restored.profileDao().get()?.name).isEqualTo("Ana")
        restored.close()
        assertThat(context.getDatabasePath(STAGED).exists()).isFalse()
    }

    @Test
    fun una_copia_de_una_version_futura_se_rechaza_y_no_deja_nada() = runBlocking {
        val db = source()
        db.profileDao().insert(profile("Ana"))
        val bytes = zip(db, schema = IsitekiDatabase.VERSION + 1)
        db.close()
        assertThat(stageBackup(context, ByteArrayInputStream(bytes), STAGED)).isEqualTo(Staged.Rejected(BackupProblem.TOO_NEW))
        assertThat(context.getDatabasePath(STAGED).exists()).isFalse()
    }

    @Test
    fun una_copia_sin_perfil_esta_vacia() = runBlocking {
        val db = source()
        val bytes = zip(db)
        db.close()
        assertThat(stageBackup(context, ByteArrayInputStream(bytes), STAGED)).isEqualTo(Staged.Rejected(BackupProblem.EMPTY))
    }

    @Test
    fun una_base_danada_se_rechaza() {
        val manifest = BackupManifest(BACKUP_FORMAT, IsitekiDatabase.VERSION, null, "test", emptyMap())
        val garbage = File(context.cacheDir, "backup-test-garbage.db").apply { writeBytes(ByteArray(8192) { 7 }) }
        val bytes = ByteArrayOutputStream().also { writeBackupZip(it, encodeBackupManifest(manifest), garbage) }.toByteArray()
        garbage.delete()
        assertThat(stageBackup(context, ByteArrayInputStream(bytes), STAGED)).isEqualTo(Staged.Rejected(BackupProblem.CORRUPT))
        assertThat(context.getDatabasePath(STAGED).exists()).isFalse()
    }

    @Test
    fun si_la_copia_no_se_puede_colocar_la_base_actual_sigue_entera() = runBlocking {
        source().close()
        IsitekiDatabase.build(context, TARGET).apply {
            profileDao().insert(profile("Actual"))
            close()
        }
        val aside = context.getDatabasePath(ASIDE)
        // Sin copia lista no hay nada que colocar: nada se borra y todo vuelve a su sitio.
        assertThat(PendingRestore.swap(context.getDatabasePath(STAGED), context.getDatabasePath(TARGET), aside)).isFalse()
        val db = IsitekiDatabase.build(context, TARGET)
        assertThat(db.profileDao().get()?.name).isEqualTo("Actual")
        db.close()
        assertThat(aside.exists()).isFalse()
    }

    private companion object {
        const val SOURCE = "backup-test-source.db"
        const val STAGED = "backup-test-staged.db"
        const val TARGET = "backup-test-target.db"
        const val ASIDE = "backup-test-aside.db"
    }
}
