package com.isiteki.app.debugtools

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.FakeAccount
import kotlinx.coroutines.test.runTest
import org.junit.Test

// «Reiniciar mis datos» cierra la sesión y borra el cursor antes de borrar la base (O-015.14).
class ResetRealDataTest {
    @Test
    fun `reiniciar sale de la cuenta, borra el cursor y despues la base y los ajustes`() = runTest {
        val account = FakeAccount(user = "u1")
        account.cursor = 42
        val steps = mutableListOf<String>()
        resetRealDataSteps(
            account = account,
            clearTables = { steps += "tablas:${account.current()?.userId}" },
            clearPreferences = { steps += "ajustes" },
            clearBootAlarms = { steps += "alarmas de arranque" },
        )
        assertThat(account.current()).isNull()
        assertThat(account.cursor).isEqualTo(0)
        // La base se borra ya sin sesión: el observador no puede ligar el perfil vacío a la cuenta.
        assertThat(steps).containsExactly("tablas:null", "ajustes", "alarmas de arranque").inOrder()
    }
}
