package com.isiteki.app.reminders

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

// Tras reiniciar, las alarmas de arranque bloqueado (O-008) solo se quitan con las normales ya programadas.
class SystemEventsReceiverTest {
    @Test
    fun `tras arrancar se reprograma y despues se quitan las de arranque bloqueado`() = runTest {
        val steps = mutableListOf<String>()
        rescheduleThenRetireLocked({ steps += "programar" }, { steps += "quitar" }, booted = true)
        assertThat(steps).containsExactly("programar", "quitar").inOrder()
    }

    @Test
    fun `si la reprogramacion falla las de arranque bloqueado siguen armadas`() = runTest {
        var retired = false
        val error = runCatching {
            rescheduleThenRetireLocked({ error("sin base") }, { retired = true }, booted = true)
        }.exceptionOrNull()
        assertThat(error).hasMessageThat().isEqualTo("sin base")
        assertThat(retired).isFalse()
    }

    @Test
    fun `un cambio de hora o de zona no toca las de arranque bloqueado`() = runTest {
        var retired = false
        rescheduleThenRetireLocked({}, { retired = true }, booted = false)
        assertThat(retired).isFalse()
    }
}
