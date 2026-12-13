package com.isiteki.app.feature.settings

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.repository.BackupRepository
import com.isiteki.app.domain.repository.BackupSummary
import com.isiteki.app.domain.repository.ExportResult
import com.isiteki.app.domain.repository.InspectResult
import com.isiteki.app.domain.rules.BackupProblem
import com.isiteki.app.domain.rules.backupProblemLine
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

// DATOS de Ajustes (D-046, O-014).
@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelTest {
    private class FakeBackup : BackupRepository {
        var exportResult: ExportResult = ExportResult.Ok
        var inspectResult: InspectResult = InspectResult.Ok(BackupSummary(dec(12), "Ana", 1234, 8))
        var confirmResult = true
        var data = true
        val calls = mutableListOf<String>()

        override suspend fun hasData(): Boolean = data

        override suspend fun export(target: String): ExportResult = exportResult.also { calls += "export:$target" }

        override suspend fun inspect(source: String): InspectResult = inspectResult.also { calls += "inspect:$source" }

        override suspend fun confirmRestore(): Boolean = confirmResult.also { calls += "confirm" }

        override suspend fun discardRestore() {
            calls += "discard"
        }
    }

    private val backup = FakeBackup()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(testMode: Boolean = false, signedIn: Boolean = false) =
        BackupViewModel(backup, FakeDateProvider(dec(13)), testMode, signedIn = { signedIn })

    @Test
    fun `exportar dice si se guardo y propone el nombre con la fecha`() {
        val vm = viewModel()
        vm.requestExport()
        assertThat(vm.state.value.exportRequest).isEqualTo("isiteki-2026-12-13.zip")
        vm.onExportLaunched()
        assertThat(vm.state.value.exportRequest).isNull()
        vm.export("content://copia")
        assertThat(vm.state.value.line).isEqualTo(BACKUP_SAVED)
        backup.exportResult = ExportResult.Nothing
        vm.export("content://copia")
        assertThat(vm.state.value.line).isEqualTo(BACKUP_NOTHING)
        backup.exportResult = ExportResult.Failed
        vm.export("content://copia")
        assertThat(vm.state.value.line).isEqualTo(BACKUP_FAILED)
    }

    @Test
    fun `sin datos no se abre el selector ni se crea ningun archivo`() {
        backup.data = false
        val vm = viewModel()
        vm.requestExport()
        assertThat(vm.state.value.exportRequest).isNull()
        assertThat(vm.state.value.line).isEqualTo(BACKUP_NOTHING)
        assertThat(backup.calls).isEmpty()
    }

    @Test
    fun `con sesion la linea dice que las tareas de la cuenta mandan`() {
        val vm = viewModel(signedIn = true)
        vm.inspect("content://copia")
        assertThat(vm.state.value.pending).endsWith("Sustituye todos tus datos. $BACKUP_CLOUD_TASKS")
        assertThat(viewModel().also { it.inspect("x") }.state.value.pending).doesNotContain(BACKUP_CLOUD_TASKS)
    }

    @Test
    fun `tras confirmar todo queda apagado hasta el reinicio`() {
        val vm = viewModel()
        vm.inspect("content://copia")
        vm.confirm()
        assertThat(vm.state.value.busy).isTrue()
        assertThat(vm.state.value.line).isEqualTo(BACKUP_RESTORING)
        vm.inspect("content://otra")
        vm.requestExport()
        assertThat(backup.calls).containsExactly("inspect:content://copia", "confirm").inOrder()
    }

    @Test
    fun `una copia valida espera confirmacion y al confirmar se reinicia`() {
        val vm = viewModel()
        vm.inspect("content://copia")
        assertThat(vm.state.value.pending).isEqualTo("Copia del 12/12/2026 · Ana · 1.234 registros · 8 tareas. Sustituye todos tus datos.")
        assertThat(vm.state.value.restart).isFalse()
        vm.confirm()
        assertThat(vm.state.value.restart).isTrue()
        assertThat(vm.state.value.pending).isNull()
        assertThat(backup.calls).containsExactly("inspect:content://copia", "confirm").inOrder()
    }

    @Test
    fun `una copia rechazada dice por que y no espera nada`() {
        backup.inspectResult = InspectResult.Rejected(BackupProblem.TOO_NEW)
        val vm = viewModel()
        vm.inspect("content://copia")
        assertThat(vm.state.value.pending).isNull()
        assertThat(vm.state.value.line).isEqualTo(backupProblemLine(BackupProblem.TOO_NEW))
    }

    @Test
    fun `cancelar olvida la copia sin tocar nada`() {
        val vm = viewModel()
        vm.inspect("content://copia")
        vm.cancel()
        assertThat(vm.state.value.pending).isNull()
        assertThat(vm.state.value.restart).isFalse()
        assertThat(backup.calls).containsExactly("inspect:content://copia", "discard").inOrder()
    }

    @Test
    fun `si la confirmacion falla no se reinicia`() {
        backup.confirmResult = false
        val vm = viewModel()
        vm.inspect("content://copia")
        vm.confirm()
        assertThat(vm.state.value.restart).isFalse()
        assertThat(vm.state.value.line).isEqualTo(BACKUP_RESTORE_FAILED)
    }

    @Test
    fun `en modo prueba no exporta ni restaura`() {
        val vm = viewModel(testMode = true)
        vm.export("content://copia")
        vm.inspect("content://copia")
        vm.confirm()
        assertThat(backup.calls).isEmpty()
    }
}
