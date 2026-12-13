package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.BackupProblem
import kotlinx.datetime.LocalDate

// Copia de todos los datos (D-046, O-014). Los archivos se eligen con el selector del sistema: aquí
// llegan como el texto de su URI, para que `domain` no conozca Android.

/** Lo que se ve de una copia antes de restaurarla. */
data class BackupSummary(val exportedOn: LocalDate?, val profileName: String, val logs: Int, val tasks: Int)

sealed interface ExportResult {
    data object Ok : ExportResult

    /** Todavía no hay perfil: no hay nada que guardar. */
    data object Nothing : ExportResult

    data object Failed : ExportResult
}

sealed interface InspectResult {
    /** La copia se puede restaurar; queda preparada hasta [BackupRepository.confirmRestore] o [BackupRepository.discardRestore]. */
    data class Ok(val summary: BackupSummary) : InspectResult

    data class Rejected(val problem: BackupProblem) : InspectResult
}

interface BackupRepository {
    /** Si hay datos reales que guardar (un perfil): sin ellos, ni se abre el selector. */
    suspend fun hasData(): Boolean

    /** Guarda todos los datos reales (base y ajustes locales) en el archivo [target]. */
    suspend fun export(target: String): ExportResult

    /**
     * Lee la copia de [source], la valida y la deja lista: abierta con las migraciones reales y con la
     * comprobación de integridad. No toca los datos actuales.
     */
    suspend fun inspect(source: String): InspectResult

    /**
     * Deja la copia preparada lista para sustituir a la actual (con sus ajustes) en el próximo arranque
     * del proceso, que hay que provocar justo después. `false` si no había ninguna preparada.
     */
    suspend fun confirmRestore(): Boolean

    /** Olvida la copia preparada sin tocar nada. */
    suspend fun discardRestore()
}
