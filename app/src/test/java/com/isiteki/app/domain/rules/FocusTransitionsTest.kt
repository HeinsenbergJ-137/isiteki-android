package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.dec
import kotlinx.datetime.TimeZone
import org.junit.Test

// Versiones y comandos explícitos del enfoque (D-032, revisión de Codex 1 y 3).
class FocusTransitionsTest {
    private val min = 60_000L
    private val t0 = 1_800_000_000_000L
    private val end = t0 + 30 * min
    private val session = FocusSession("h", dec(9), 30, t0, id = "s1")

    @Test
    fun `cada transicion sube la revision`() {
        val paused = applyFocusCommand(session, session.ref, FocusCommand.PAUSE, t0 + min)!!
        assertThat(paused.isPaused).isTrue()
        assertThat(paused.ref).isEqualTo(FocusRef("s1", 1))
        val resumed = applyFocusCommand(paused, paused.ref, FocusCommand.RESUME, t0 + 2 * min)!!
        assertThat(resumed.isPaused).isFalse()
        assertThat(resumed.revision).isEqualTo(2)
    }

    @Test
    fun `un comando de otra sesion o de una version anterior no se aplica`() {
        assertThat(applyFocusCommand(session, FocusRef("s0", 0), FocusCommand.PAUSE, t0 + min)).isNull()
        val paused = applyFocusCommand(session, session.ref, FocusCommand.PAUSE, t0 + min)!!
        assertThat(applyFocusCommand(paused, session.ref, FocusCommand.RESUME, t0 + 2 * min)).isNull()
    }

    @Test
    fun `PAUSE solo corriendo y antes del fin, RESUME solo en pausa`() {
        assertThat(applyFocusCommand(session, session.ref, FocusCommand.RESUME, t0 + min)).isNull()
        assertThat(applyFocusCommand(session, session.ref, FocusCommand.PAUSE, end)).isNull()
        val paused = session.pause(t0 + min).copy(revision = 1)
        assertThat(applyFocusCommand(paused, paused.ref, FocusCommand.PAUSE, t0 + 2 * min)).isNull()
    }

    @Test
    fun `+5 MIN solo con el tiempo cumplido y una vez por cada fin`() {
        assertThat(applyFocusCommand(session, session.ref, FocusCommand.EXTEND, end - min)).isNull()
        val extended = applyFocusCommand(session, session.ref, FocusCommand.EXTEND, end + min)!!
        assertThat(extended.plannedMinutes).isEqualTo(30 + FOCUS_EXTEND_MINUTES)
        // El segundo toque lleva la versión del primer fin: caducó.
        assertThat(applyFocusCommand(extended, session.ref, FocusCommand.EXTEND, end + 10 * min)).isNull()
        // Cumplido el nuevo fin, se puede volver a alargar con la versión nueva.
        assertThat(applyFocusCommand(extended, extended.ref, FocusCommand.EXTEND, end + 10 * min)).isNotNull()
    }

    @Test
    fun `quitar la actualizacion en vivo se recuerda en la sesion sin cambiar la revision`() {
        val dismissed = dismissLiveUpdate(session, "s1")!!
        assertThat(dismissed.liveUpdateDismissed).isTrue()
        assertThat(dismissed.revision).isEqualTo(0)
        assertThat(focusNotificationView(dismissed, "Entrenar", t0, TimeZone.UTC).promote).isFalse()
        assertThat(focusNotificationView(session, "Entrenar", t0, TimeZone.UTC).promote).isTrue()
        // De otra sesión, o ya anotado: nada.
        assertThat(dismissLiveUpdate(session, "s0")).isNull()
        assertThat(dismissLiveUpdate(dismissed, "s1")).isNull()
        // Sigue anotado tras pausar.
        assertThat(applyFocusCommand(dismissed, dismissed.ref, FocusCommand.PAUSE, t0 + min)!!.liveUpdateDismissed).isTrue()
    }

    @Test
    fun `la alarma de fin vale solo para la misma version, corriendo y cumplida`() {
        assertThat(isCurrentFocusEnd(session, session.ref, end)).isTrue()
        assertThat(isCurrentFocusEnd(null, session.ref, end)).isFalse()
        assertThat(isCurrentFocusEnd(session, FocusRef("s2", 0), end)).isFalse()
        assertThat(isCurrentFocusEnd(session.copy(revision = 1), session.ref, end)).isFalse()
        assertThat(isCurrentFocusEnd(session, session.ref, end - 1)).isFalse()
    }
}
