package com.isiteki.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.isiteki.app.data.focus.DataStoreFocusRepository
import com.isiteki.app.domain.repository.FocusStartResult
import com.isiteki.app.domain.rules.FocusSession
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Test

// Sesión de enfoque en DataStore (D-032): una a la vez y sobrevive a que la app muera.
class FocusRepositoryTest {

    private val dir: File = Files.createTempDirectory("focus").toFile()
    private val scopes = mutableListOf<CoroutineScope>()
    private val session = FocusSession("h", LocalDate(2026, 12, 9), 45, 1_000L)

    /** Un DataStore sobre el mismo archivo, como el de un proceso nuevo. */
    private fun open(): DataStoreFocusRepository {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { scopes += it }
        return DataStoreFocusRepository(PreferenceDataStoreFactory.create(scope = scope) { File(dir, "prefs.preferences_pb") })
    }

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        dir.deleteRecursively()
    }

    @Test
    fun `solo hay una sesion a la vez`() = runBlocking {
        val repo = open()
        assertThat(repo.observe().first()).isNull()
        assertThat(repo.start(session)).isEqualTo(FocusStartResult.Started(session))
        val other = session.copy(habitId = "otro")
        assertThat(repo.start(other)).isEqualTo(FocusStartResult.Busy(session))
        assertThat(repo.observe().first()).isEqualTo(session)
    }

    @Test
    fun `pausar, seguir y terminar solo tocan la sesion de ese habito`() = runBlocking {
        val repo = open()
        repo.start(session)
        assertThat(repo.update("otro") { it.pause(2_000) }).isNull()
        assertThat(repo.update("h") { it.pause(2_000) }).isEqualTo(session.copy(pausedAtMillis = 2_000))
        assertThat(repo.update("h") { it.resume(5_000) }).isEqualTo(session.copy(pausedTotalMillis = 3_000))
        repo.end("otro")
        assertThat(repo.observe().first()).isNotNull()
        repo.end("h")
        assertThat(repo.observe().first()).isNull()
    }

    @Test
    fun `la app muere y vuelve con la misma sesion`() = runBlocking {
        val paused = session.pause(10_000)
        open().apply {
            start(session)
            update("h") { paused }
        }
        scopes.forEach { it.cancel() }
        assertThat(open().observe().first()).isEqualTo(paused)
    }

    @Test
    fun `Enfoque de 1 minuto se guarda aparte y empieza apagado`() = runBlocking {
        val repo = open()
        assertThat(repo.observeOneMinute().first()).isFalse()
        repo.setOneMinute(true)
        assertThat(repo.observeOneMinute().first()).isTrue()
        assertThat(repo.observe().first()).isNull()
    }
}
