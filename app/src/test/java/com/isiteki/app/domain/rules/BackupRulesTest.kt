package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.repository.LocalSettings
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Test

// Copia de todos los datos (D-046, O-014): manifiesto, versiones y ajustes.
class BackupRulesTest {
    private val day = LocalDate(2026, 12, 13)

    private fun manifest(schema: Int = 11, format: Int = BACKUP_FORMAT, settings: Map<String, String> = emptyMap()) =
        BackupManifest(format, schema, day, "0.1", settings)

    @Test
    fun `el manifiesto va y vuelve igual, con saltos de linea y barras en los valores`() {
        val original = manifest(settings = mapOf("a" to "uno\ndos\\tres=4", "b" to ""))
        assertThat(parseBackupManifest(encodeBackupManifest(original))).isEqualTo(original)
    }

    @Test
    fun `un texto que no es de Isiteki no es una copia`() {
        assertThat(parseBackupManifest("app=otra\nformat=1\nschema=11")).isNull()
        assertThat(parseBackupManifest("")).isNull()
        assertThat(parseBackupManifest("app=isiteki\nformat=x\nschema=11")).isNull()
        assertThat(checkBackupManifest(null, 11)).isEqualTo(BackupProblem.NOT_BACKUP)
    }

    @Test
    fun `una copia de una version futura se rechaza`() {
        assertThat(checkBackupManifest(manifest(schema = 12), 11)).isEqualTo(BackupProblem.TOO_NEW)
        assertThat(checkBackupManifest(manifest(format = BACKUP_FORMAT + 1), 11)).isEqualTo(BackupProblem.TOO_NEW)
    }

    @Test
    fun `una copia de la misma version o anterior con migracion vale`() {
        assertThat(checkBackupManifest(manifest(schema = 11), 11)).isNull()
        assertThat(checkBackupManifest(manifest(schema = BACKUP_MIN_SCHEMA), 11)).isNull()
        assertThat(checkBackupManifest(manifest(schema = BACKUP_MIN_SCHEMA - 1), 11)).isEqualTo(BackupProblem.TOO_OLD)
    }

    @Test
    fun `los ajustes van y vuelven igual`() {
        val settings = BackupSettings(
            LocalSettings(
                hardMode = false,
                editHintSeen = true,
                fullDayCelebratedOn = day,
                morningReminder = false,
                eveningReminder = true,
                eveningTime = LocalTime(21, 30),
                soundsEnabled = false,
                habitAlarmsEnabled = false,
                plannedDates = setOf(day, LocalDate(2026, 12, 14)),
                lowMoodDismissed = setOf(LowMoodDismissal("perfil-1", LocalDate(2026, 12, 7))),
                habitsGrid = true,
            ),
            notificationsEnabled = false,
        )
        val text = encodeBackupManifest(manifest(settings = backupSettings(settings)))
        assertThat(restoredSettings(requireNotNull(parseBackupManifest(text)).settings)).isEqualTo(settings)
    }

    @Test
    fun `ajustes que faltan o no se entienden quedan en su valor por defecto`() {
        val restored = restoredSettings(mapOf("hard_mode" to "quizá", "evening_time" to "25:99", "planned_dates" to "x,2026-12-13"))
        assertThat(restored.settings.hardMode).isEqualTo(LocalSettings().hardMode)
        assertThat(restored.settings.eveningTime).isEqualTo(LocalSettings().eveningTime)
        assertThat(restored.settings.plannedDates).containsExactly(day)
        assertThat(restored.notificationsEnabled).isTrue()
    }

    @Test
    fun `cada problema tiene su linea sin culpa`() {
        BackupProblem.entries.forEach { assertThat(backupProblemLine(it)).isNotEmpty() }
        assertThat(backupFileName(day)).isEqualTo("isiteki-2026-12-13.zip")
    }
}
