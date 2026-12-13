package com.isiteki.app.data.backup

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.rules.BACKUP_DATABASE_ENTRY
import com.isiteki.app.domain.rules.BACKUP_MANIFEST_ENTRY
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

// El archivo de la copia (D-046): ida y vuelta, archivos que no son copias y archivos dañados.
class BackupZipTest {
    @get:Rule val tmp = TemporaryFolder()

    private val dbBytes = ByteArray(10_000) { (it % 251).toByte() }

    private fun backup(manifest: String = "app=isiteki\n"): ByteArray {
        val db = tmp.newFile("source.db").apply { writeBytes(dbBytes) }
        return ByteArrayOutputStream().also { writeBackupZip(it, manifest, db) }.toByteArray()
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
    }.toByteArray()

    private fun target() = File(tmp.root, "restore.db")

    @Test
    fun `la copia va y vuelve igual`() {
        val target = target()
        val read = readBackupZip(ByteArrayInputStream(backup("app=isiteki\nschema=11\n")), target)
        assertThat(read).isEqualTo(ZipRead.Ok("app=isiteki\nschema=11\n"))
        assertThat(target.readBytes()).isEqualTo(dbBytes)
    }

    @Test
    fun `un archivo que no es un zip no es una copia`() {
        val read = readBackupZip(ByteArrayInputStream("hola, esto es texto".toByteArray()), target())
        assertThat(read).isEqualTo(ZipRead.NotBackup)
        assertThat(target().exists()).isFalse()
    }

    @Test
    fun `un zip sin la base o sin el manifiesto no es una copia`() {
        assertThat(readBackupZip(ByteArrayInputStream(zip(BACKUP_MANIFEST_ENTRY to "app=isiteki".toByteArray())), target()))
            .isEqualTo(ZipRead.NotBackup)
        assertThat(readBackupZip(ByteArrayInputStream(zip(BACKUP_DATABASE_ENTRY to dbBytes)), target())).isEqualTo(ZipRead.NotBackup)
        assertThat(target().exists()).isFalse()
    }

    @Test
    fun `una copia cortada esta danada`() {
        val bytes = backup()
        val cut = bytes.copyOf(bytes.size / 2)
        assertThat(readBackupZip(ByteArrayInputStream(cut), target())).isNotInstanceOf(ZipRead.Ok::class.java)
    }

    @Test
    fun `una entrada que pasa de su tope esta danada`() {
        val read = readBackupZip(ByteArrayInputStream(backup()), target(), maxDatabase = 1_000)
        assertThat(read).isEqualTo(ZipRead.Corrupt)
        assertThat(target().exists()).isFalse()
    }

    @Test
    fun `una entrada con ruta nunca escribe fuera del destino`() {
        val bytes = zip(
            BACKUP_MANIFEST_ENTRY to "app=isiteki".toByteArray(),
            "../fuera.db" to "malo".toByteArray(),
            BACKUP_DATABASE_ENTRY to dbBytes,
        )
        assertThat(readBackupZip(ByteArrayInputStream(bytes), target())).isInstanceOf(ZipRead.Ok::class.java)
        assertThat(File(tmp.root.parentFile, "fuera.db").exists()).isFalse()
    }

    @Test
    fun `demasiadas entradas es un archivo manipulado`() {
        val many = (1..20).map { "relleno-$it" to ByteArray(1) }.toTypedArray()
        val bytes = zip(BACKUP_MANIFEST_ENTRY to "app=isiteki".toByteArray(), BACKUP_DATABASE_ENTRY to dbBytes, *many)
        assertThat(readBackupZip(ByteArrayInputStream(bytes), target())).isEqualTo(ZipRead.Corrupt)
        assertThat(target().exists()).isFalse()
    }
}
