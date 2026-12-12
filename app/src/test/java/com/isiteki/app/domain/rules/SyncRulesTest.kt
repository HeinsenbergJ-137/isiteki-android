package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.RemoteTask
import com.isiteki.app.testing.dec
import org.junit.Test

class SyncRulesTest {
    private fun remote(updated: Long, deleted: Boolean = false, revision: Long? = null) =
        RemoteTask("t", "T", dec(10), null, null, null, null, false, deleted, 1, updated, revision)

    @Test
    fun `la regla de conflicto por tarea`() {
        assertThat(mergeRemote(null, remote(5))).isEqualTo(MergeDecision.APPLY)
        // Un borrado local no se revive; uno de la nube se aplica.
        assertThat(mergeRemote(LocalSyncState(1, pending = false, isDeleted = true), remote(9))).isEqualTo(MergeDecision.KEEP_LOCAL)
        assertThat(
            mergeRemote(LocalSyncState(9, pending = true, isDeleted = false), remote(1, deleted = true)),
        ).isEqualTo(MergeDecision.APPLY)
        // Pendiente y más reciente: se conserva; más antiguo o ya subido: manda la nube.
        assertThat(mergeRemote(LocalSyncState(9, pending = true, isDeleted = false), remote(5))).isEqualTo(MergeDecision.KEEP_LOCAL)
        assertThat(mergeRemote(LocalSyncState(3, pending = true, isDeleted = false), remote(5))).isEqualTo(MergeDecision.APPLY)
        assertThat(mergeRemote(LocalSyncState(9, pending = false, isDeleted = false), remote(5))).isEqualTo(MergeDecision.APPLY)
    }

    @Test
    fun `el cursor avanza a la mayor revision`() {
        assertThat(nextCursor(4, emptyList())).isEqualTo(4)
        assertThat(nextCursor(4, listOf(remote(1, revision = 7), remote(1, revision = 5)))).isEqualTo(7)
    }

    @Test
    fun `correo y codigo`() {
        assertThat(emailInput("  Jesus@Ejemplo.COM ")).isEqualTo("jesus@ejemplo.com")
        assertThat(isValidEmail("jesus@ejemplo.com")).isTrue()
        assertThat(isValidEmail("jesus@ejemplo")).isFalse()
        assertThat(isValidEmail("a b@c.com")).isFalse()
        assertThat(otpInput("12 34-56x789012")).isEqualTo("1234567890")
        assertThat(isValidOtp("12345")).isFalse()
        assertThat(isValidOtp("123456")).isTrue()
    }

    @Test
    fun `la version local nunca va hacia atras`() {
        assertThat(nextTaskVersion(now = 500, previous = 100)).isEqualTo(500)
        // Reloj atrasado o tarea que vino de un móvil adelantado: una más que la anterior.
        assertThat(nextTaskVersion(now = 100, previous = 9_000)).isEqualTo(9_001)
        // Dos escrituras en el mismo milisegundo no se confunden.
        assertThat(nextTaskVersion(now = 100, previous = 100)).isEqualTo(101)
    }
}
