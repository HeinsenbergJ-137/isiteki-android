package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.dec
import kotlinx.datetime.TimeZone
import org.junit.Test

// Notificación fijada del enfoque (D-032, etapa 2): textos, fin en el reloj real y aviso de fin.
class FocusNotificationRulesTest {
    private val min = 60_000L

    // 1_800_000_000_000 ms = 2027-01-15T08:00:00Z.
    private val t0 = 1_800_000_000_000L
    private val session = FocusSession("h", dec(9), plannedMinutes = 30, startedAtMillis = t0)

    @Test
    fun `corriendo dice la hora de fin y lleva el cronometro`() {
        val view = focusNotificationView(session, "Entrenar", t0 + 5 * min + 47_000, TimeZone.UTC)
        assertThat(view.title).isEqualTo("Entrenar")
        assertThat(view.text).isEqualTo("Enfoque · termina a las 08:30")
        assertThat(view.paused).isFalse()
        assertThat(view.realEndsAtMillis).isEqualTo(t0 + 30 * min)
        assertThat(view.progress).isEqualTo(347)
        assertThat(view.progressMax).isEqualTo(1800)
        // Corriendo, el chip muestra el cronómetro del sistema: nada de texto que se quede viejo.
        assertThat(view.shortText).isNull()
    }

    @Test
    fun `en pausa dice los minutos que quedan, redondeados hacia arriba`() {
        val paused = session.pause(t0 + 5 * min + 47_000)
        val view = focusNotificationView(paused, "Entrenar", t0 + 20 * min, TimeZone.UTC)
        // Quedan 24:13: se dice 25, como las horas que faltan.
        assertThat(view.text).isEqualTo("En pausa · quedan 25 min")
        assertThat(view.shortText).isEqualTo("25 min")
        assertThat(view.paused).isTrue()
    }

    @Test
    fun `en pausa con menos de un minuto dice 1 min`() {
        val paused = session.pause(t0 + 29 * min + 50_000)
        assertThat(focusNotificationView(paused, "Entrenar", t0 + 29 * min + 50_000, TimeZone.UTC).text)
            .isEqualTo("En pausa · quedan 1 min")
    }

    @Test
    fun `con fecha simulada el fin real es los mismos dias atras a la misma hora`() {
        val view = focusNotificationView(session, "Entrenar", t0, TimeZone.UTC, offsetDays = 2)
        assertThat(view.realEndsAtMillis).isEqualTo(t0 + 30 * min - 2 * 24 * 60 * min)
        assertThat(view.text).isEqualTo("Enfoque · termina a las 08:30")
    }

    @Test
    fun `el aviso de fin suena solo recien cumplido`() {
        val end = t0 + 30 * min
        assertThat(shouldSoundFocusEnd(session, end)).isTrue()
        assertThat(shouldSoundFocusEnd(session, end + 59_000)).isTrue()
        assertThat(shouldSoundFocusEnd(session, end + 61_000)).isFalse()
        assertThat(shouldSoundFocusEnd(session, end - 1)).isFalse()
    }

    @Test
    fun `una alarma de fin vale solo para la misma sesion sin cambios`() {
        val end = t0 + 30 * min
        assertThat(isCurrentFocusEnd(session, "h", end, end)).isTrue()
        assertThat(isCurrentFocusEnd(session, "otro", end, end)).isFalse()
        assertThat(isCurrentFocusEnd(null, "h", end, end)).isFalse()
        // +5 MIN: el fin se movió, la alarma antigua no vale.
        assertThat(isCurrentFocusEnd(session.extend(end - min), "h", end, end)).isFalse()
        // En pausa no se cumple.
        assertThat(isCurrentFocusEnd(session.pause(end - min), "h", end, end)).isFalse()
        // Aún no se cumplió (reloj cambiado).
        assertThat(isCurrentFocusEnd(session, "h", end, end - 1)).isFalse()
    }

    @Test
    fun `un dia cerrado se dice sin reproches`() {
        assertThat(focusLogNotice(LogCheck.OUT_OF_WINDOW)).isEqualTo("Ese día ya está cerrado.")
    }
}
