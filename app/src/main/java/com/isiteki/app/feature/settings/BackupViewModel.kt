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
    val pending: String? = null,
    val line: String? = null,
    /** Tras confirmar: la app se cierra y se vuelve a abrir con la copia. */
    val restart: Boolean = false,
)

internal const val BACKUP_TEST_MODE = "La copia solo guarda y restaura los datos reales."
internal const val BACKUP_SAVED = "Copia guardada."
internal const val BACKUP_NOTHING = "Todavía no hay datos que guardar."
internal const val BACKUP_FAILED = "No se pudo guardar la copia. Prueba otra carpeta."
internal const val BACKUP_RESTORE_FAILED = "No se pudo restaurar. Vuelve a elegir la copia."

/**
 * DATOS de Ajustes (D-046, O-014): exportar todo a un archivo y restaurarlo, por ejemplo al pasar de
 * la compilación debug a la firmada. Restaurar pide confirmar en línea, sin ventana.
 */
class BackupViewModel(
    private val backup: BackupRepository,
    private val dates: DateProvider,
    testMode: Boolean,
) : ViewModel() {
    private val _state = MutableStateFlow(BackupUi(testMode = testMode))
    val state: StateFlow<BackupUi> = _state

    /** Nombre que propone el selector del sistema al exportar. */
    fun exportName(): String = backupFileName(dates.currentDate())

    fun export(target: String) = run {
        val line = when (backup.export(target)) {
            ExportResult.Ok -> BACKUP_SAVED
            ExportResult.Nothing -> BACKUP_NOTHING
            ExportResult.Failed -> BACKUP_FAILED
        }
        _state.update { it.copy(line = line) }
    }

    fun inspect(source: String) = run {
        when (val result = backup.inspect(source)) {
            is InspectResult.Ok -> _state.update { it.copy(pending = summaryLine(result.summary), line = null) }
            is InspectResult.Rejected -> _state.update { it.copy(pending = null, line = backupProblemLine(result.problem)) }
        }
    }

    fun confirm() = run {
        if (backup.confirmRestore()) {
            _state.update { it.copy(pending = null, line = null, restart = true) }
        } else {
            _state.update { it.copy(pending = null, line = BACKUP_RESTORE_FAILED) }
        }
    }

    fun cancel() = run {
        backup.discardRestore()
        _state.update { it.copy(pending = null, line = null) }
    }

    private fun run(block: suspend () -> Unit) {
        if (_state.value.testMode || _state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}

/** `Copia del 12/12/2026 · Ana · 1.234 registros · 8 tareas. Sustituye todos tus datos.` */
internal fun summaryLine(s: BackupSummary): String {
    val date = s.exportedOn?.let { "Copia del ${formatNumericDate(it)}" } ?: "Copia"
    return "$date · ${s.profileName} · ${formatThousands(
        s.logs,
    )} registros · ${formatThousands(s.tasks)} tareas. Sustituye todos tus datos."
}
