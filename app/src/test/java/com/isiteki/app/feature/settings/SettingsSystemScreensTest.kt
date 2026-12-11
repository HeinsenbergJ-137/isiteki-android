package com.isiteki.app.feature.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

// Pantallas del sistema de Ajustes > Avisos (D-038, hallazgo de Codex del 2026-12-11).
class SettingsSystemScreensTest {

    @Test
    fun `si la primera pantalla se abre no se prueba la siguiente`() {
        val opened = mutableListOf<String>()
        val ok = openFirstAvailable({ opened += "bateria" }, { opened += "ficha" })
        assertThat(ok).isTrue()
        assertThat(opened).containsExactly("bateria")
    }

    @Test
    fun `si el sistema bloquea la primera con SecurityException se abre la ficha sin cerrar la app`() {
        val opened = mutableListOf<String>()
        val ok = openFirstAvailable({ throw SecurityException("bloqueada") }, { opened += "ficha" })
        assertThat(ok).isTrue()
        assertThat(opened).containsExactly("ficha")
    }

    @Test
    fun `si ninguna se abre devuelve false para avisar`() {
        val ok = openFirstAvailable({ throw SecurityException("bloqueada") }, { throw SecurityException("tampoco") })
        assertThat(ok).isFalse()
    }
}
