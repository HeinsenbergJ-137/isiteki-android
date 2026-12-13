package com.isiteki.app.data.backup

import com.isiteki.app.domain.rules.BACKUP_DATABASE_ENTRY
import com.isiteki.app.domain.rules.BACKUP_MANIFEST_ENTRY
import com.isiteki.app.domain.rules.BACKUP_MAX_DATABASE_BYTES
import com.isiteki.app.domain.rules.BACKUP_MAX_ENTRIES
import com.isiteki.app.domain.rules.BACKUP_MAX_MANIFEST_BYTES
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// El archivo de la copia (D-046): un ZIP con el manifiesto y la base. Solo Java, sin Android, para
// probarlo en la JVM.

/** Escribe la copia: primero el manifiesto, después la base [database]. */
fun writeBackupZip(out: OutputStream, manifest: String, database: File) {
    ZipOutputStream(out.buffered()).use { zip ->
        zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
        zip.write(manifest.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        zip.putNextEntry(ZipEntry(BACKUP_DATABASE_ENTRY))
        database.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }
}

/** Lo leído de una copia: el manifiesto en texto, o `null` si faltaba alguna de las dos entradas. */
sealed interface ZipRead {
    data class Ok(val manifest: String) : ZipRead

    /** No es un ZIP o le falta una entrada: no es una copia. */
    data object NotBackup : ZipRead

    /** Es un ZIP pero está cortado o una entrada pasa de su tope. */
    data object Corrupt : ZipRead
}

/**
 * Lee la copia de [input] y deja la base en [databaseTarget]. Ignora cualquier otra entrada y nunca
 * escribe fuera de [databaseTarget] (el nombre de las entradas no se usa como ruta).
 */
fun readBackupZip(
    input: InputStream,
    databaseTarget: File,
    maxManifest: Long = BACKUP_MAX_MANIFEST_BYTES,
    maxDatabase: Long = BACKUP_MAX_DATABASE_BYTES,
    maxEntries: Int = BACKUP_MAX_ENTRIES,
): ZipRead {
    databaseTarget.delete()
    var manifest: String? = null
    var database = false
    var entries = 0
    try {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > maxEntries) return ZipRead.Corrupt.also { databaseTarget.delete() }
                when (entry.name) {
                    BACKUP_MANIFEST_ENTRY -> manifest = zip.readCapped(maxManifest)?.toString(Charsets.UTF_8) ?: return ZipRead.Corrupt
                    BACKUP_DATABASE_ENTRY -> {
                        val complete = databaseTarget.outputStream().use { zip.copyCapped(it, maxDatabase) }
                        if (!complete) return ZipRead.Corrupt.also { databaseTarget.delete() }
                        database = true
                    }
                }
                zip.closeEntry()
            }
        }
    } catch (_: ZipException) {
        return if (manifest == null && !database) ZipRead.NotBackup else ZipRead.Corrupt
    } catch (_: IOException) {
        return ZipRead.Corrupt
    }
    val text = manifest
    return if (text == null || !database) ZipRead.NotBackup.also { databaseTarget.delete() } else ZipRead.Ok(text)
}

/** Los bytes de la entrada actual, o `null` si pasan de [max]. */
private fun InputStream.readCapped(max: Long): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    return if (copyCapped(out, max)) out.toByteArray() else null
}

/** Copia la entrada actual a [out]; `false` si pasa de [max] bytes. */
private fun InputStream.copyCapped(out: OutputStream, max: Long): Boolean {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) return true
        total += n
        if (total > max) return false
        out.write(buffer, 0, n)
    }
}
