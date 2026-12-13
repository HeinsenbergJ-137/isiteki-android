package com.isiteki.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.repository.BackupRepository
import com.isiteki.app.domain.repository.BackupSummary
import com.isiteki.app.domain.repository.ExportResult
import com.isiteki.app.domain.repository.InspectResult
import com.isiteki.app.domain.rules.backupFileName
import com.isiteki.app.domain.rules.backupProblemLine
import com.isiteki.app.domain.rules.formatThousands
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.ui.formatNumericDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado de DATOS (D-046). [pending]: la copia leída que espera `SUSTITUIR MIS DATOS`. */
data class BackupUi(
    val testMode: Boolean = false,
    val busy: Boolean = false,
    /** Qué se está haciendo mientras [busy]: las filas se apagan y esta línea lo dice. */
    val busyLine: String? = null,
    val pending: String? = null,
    /** Nombre propuesto para el selector de exportar; la pantalla lo abre y llama a `onExportLaunched`. */
    val exportRequest: String? = null,
    val line: String? = null,
    /** Tras confirmar: la app se cierra y se vuelve a abrir con la copia. */
    val restart: Boolean = false,
)

internal const val BACKUP_TEST_MODE = "La copia solo guarda y restaura los datos reales."
internal const val BACKUP_SAVED = "Copia guardada."
internal const val BACKUP_NOTHING = "Todavía no hay datos que guardar."
internal const val BACKUP_FAILED = "No se pudo guardar la copia. Prueba otra carpeta."
internal const val BACKUP_RESTORE_FAILED = "No se pudo restaurar. Vuelve a elegir la copia."
internal const val BACKUP_CHECKING = "Comprobando tus datos."
internal const val BACKUP_SAVING = "Guardando la copia."
internal const val BACKUP_READING = "Leyendo la copia."
internal const val BACKUP_RESTORING = "Restaurando. La app se vuelve a abrir."

/** Con sesión, la nube manda en las tareas (D-046): la copia no pisa lo editado después en otro móvil. */
internal const val BACKUP_CLOUD_TASKS = "Tus tareas de la cuenta mandan sobre las de la copia."

/**
 * DATOS de Ajustes (D-046, O-014): exportar todo a un archivo y restaurarlo, por ejemplo al pasar de
 * la compilación debug a la firmada. Restaurar pide confirmar en línea, sin ventana.
 */
class BackupViewModel(
    private val backup: BackupRepository,
    private val dates: DateProvider,
    testMode: Boolean,
    /** Si hay sesión de cuenta (D-044): entonces las tareas de la nube mandan sobre las de la copia. */
    private val signedIn: () -> Boolean = { false },
) : ViewModel() {
    private val _state = MutableStateFlow(BackupUi(testMode = testMode))
    val state: StateFlow<BackupUi> = _state

    /** `EXPORTAR`: sin datos lo dice sin abrir el selector; con datos, pide abrirlo con el nombre del día. */
    fun requestExport() = run(BACKUP_CHECKING) {
        if (backup.hasData()) {
            _state.update { it.copy(exportRequest = backupFileName(dates.currentDate()), line = null) }
        } else {
            _state.update { it.copy(line = BACKUP_NOTHING) }
        }
    }

    fun onExportLaunched() = _state.update { it.copy(exportRequest = null) }

    fun export(target: String) = run(BACKUP_SAVING) {
        val line = when (backup.export(target)) {
            ExportResult.Ok -> BACKUP_SAVED
            ExportResult.Nothing -> BACKUP_NOTHING
            ExportResult.Failed -> BACKUP_FAILED
        }
        _state.update { it.copy(line = line) }
    }

    fun inspect(source: String) = run(BACKUP_READING) {
        when (val result = backup.inspect(source)) {
            is InspectResult.Ok -> _state.update { it.copy(pending = summaryLine(result.summary, signedIn()), line = null) }
            is InspectResult.Rejected -> _state.update { it.copy(pending = null, line = backupProblemLine(result.problem)) }
        }
    }

    fun confirm() = run(BACKUP_RESTORING) {
        if (backup.confirmRestore()) {
            // Se queda ocupado: la app se reinicia ya y nada más debe escribir en la base actual.
            _state.update { it.copy(pending = null, line = BACKUP_RESTORING, restart = true) }
        } else {
            _state.update { it.copy(pending = null, line = BACKUP_RESTORE_FAILED) }
        }
    }

    fun cancel() = run(null) {
        backup.discardRestore()
        _state.update { it.copy(pending = null, line = null) }
    }

    /** Una sola operación a la vez; tras confirmar una restauración, ninguna más. */
    private fun run(busyLine: String?, block: suspend () -> Unit) {
        val s = _state.value
        if (s.testMode || s.busy || s.restart) return
        _state.update { it.copy(busy = true, busyLine = busyLine) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busy = it.restart, busyLine = null) }
            }
        }
    }
}

/** `Copia del 12/12/2026 · Ana · 1.234 registros · 8 tareas. Sustituye todos tus datos.` y, con sesión, quién manda en las tareas. */
internal fun summaryLine(s: BackupSummary, signedIn: Boolean = false): String {
    val date = s.exportedOn?.let { "Copia del ${formatNumericDate(it)}" } ?: "Copia"
    val counts = "${formatThousands(s.logs)} registros · ${formatThousands(s.tasks)} tareas"
    val base = "$date · ${s.profileName} · $counts. Sustituye todos tus datos."
    return if (signedIn) "$base $BACKUP_CLOUD_TASKS" else base
}
