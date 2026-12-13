package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import org.junit.Test

// Alarmas fuertes tras reiniciar con el móvil bloqueado (O-008).
class BootAlarmRulesTest {
    private val seven = Instant.parse("2026-12-14T06:00:00Z") // 07:00 en Madrid
    private fun alarm(id: String, trigger: Instant, title: String = "Entrenar · 07:00") =
        BootAlarm(id, LocalDate(2026, 12, 14), trigger, trigger, "REAL", title, "Hora de entrenar.")

    @Test
    fun `una alarma guardada se recupera igual, tambien con separadores raros en el titulo`() {
        val original = alarm("habit|train|2026-12-14", seven, title = "Leer | 20 págs · 07:00")
        assertThat(decodeBootAlarm(encodeBootAlarm(original))).isEqualTo(original)
        // El separador interno no puede romper los campos: se cambia por un espacio.
        val odd = alarm("task|t1|2026-12-14", seven, title = "a\u001Fb")
        assertThat(decodeBootAlarm(encodeBootAlarm(odd))?.title).isEqualTo("a b")
    }

    @Test
    fun `un texto danado o de otra version no da alarma`() {
        assertThat(decodeBootAlarm("")).isNull()
        assertThat(decodeBootAlarm("a\u001Fb\u001Fc")).isNull()
        assertThat(decodeBootAlarm(encodeBootAlarm(alarm("x", seven)).replace("2026-12-14", "ayer"))).isNull()
    }

    @Test
    fun `al arrancar bloqueado se arman solo las que aun no han sonado, por instante`() {
        // Reinicio a las 06:50: la de las 07:00 se arma; la de las 06:30 ya pasó con el móvil apagado.
        val now = seven - 10.minutes
        val list = listOf(alarm("b", seven + 60.minutes), alarm("past", seven - 30.minutes), alarm("a", seven))
        assertThat(bootAlarmsToArm(list, now).map { it.id }).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `bloqueado solo se muestra dentro de la tolerancia de entrega`() {
        val a = alarm("a", seven)
        assertThat(isLockedDeliveryOnTime(a, seven)).isTrue()
        assertThat(isLockedDeliveryOnTime(a, seven + 10.minutes)).isTrue()
        assertThat(isLockedDeliveryOnTime(a, seven + 20.minutes)).isFalse()
        assertThat(isLockedDeliveryOnTime(a, seven - 5.minutes)).isFalse()
        assertThat(LOCKED_ALARM_TIMEOUT).isEqualTo(ALARM_RING_MINUTES.minutes)
    }
}
