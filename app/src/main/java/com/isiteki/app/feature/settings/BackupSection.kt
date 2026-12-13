package com.isiteki.app.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.isiteki.app.domain.rules.BACKUP_MIME

/**
 * DATOS (D-046, O-014): `EXPORTAR` guarda todo en un archivo que eliges; `RESTAURAR` lee una copia, la
 * enseña en una línea y espera `SUSTITUIR MIS DATOS`. Sin ventanas: todo en la propia lista.
 */
@Composable
internal fun BackupSection(onRestart: () -> Unit, viewModel: BackupViewModel = viewModel(factory = SettingsFeature.BackupFactory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Restaurada: la app se cierra y arranca de nuevo con la copia (D-046).
    LaunchedEffect(state.restart) { if (state.restart) onRestart() }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME)) { uri ->
        uri?.let { viewModel.export(it.toString()) }
    }
    // Con datos, el VM pide abrir el selector de exportar una vez.
    LaunchedEffect(state.exportRequest) {
        state.exportRequest?.let { name ->
            viewModel.onExportLaunched()
            exporter.launch(name)
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.inspect(it.toString()) }
    }
    Column {
        Label("DATOS")
        if (state.testMode) {
            InfoLine("[$BACKUP_TEST_MODE]")
            return@Column
        }
        val pending = state.pending
        if (pending == null) {
            ValueRow("Exportar copia", "EXPORTAR ›", enabled = !state.busy, onClick = viewModel::requestExport)
            ValueRow("Restaurar copia", "RESTAURAR ›", enabled = !state.busy) {
                importer.launch(arrayOf(BACKUP_MIME, "application/octet-stream"))
            }
        } else {
            InfoLine("[$pending]")
            ValueRow("Restaurar", "SUSTITUIR MIS DATOS ›", enabled = !state.busy, onClick = viewModel::confirm)
            ValueRow("Cancelar", "CANCELAR ›", enabled = !state.busy, onClick = viewModel::cancel)
        }
        // Ocupado: las filas se ven apagadas y esta línea dice qué pasa.
        (state.busyLine ?: state.line)?.let { InfoLine("[$it]") }
    }
}
