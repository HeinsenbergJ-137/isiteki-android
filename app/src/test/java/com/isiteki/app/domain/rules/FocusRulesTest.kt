package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.PendingHabitChange
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertThrows
import org.junit.Test

// Temporizador de enfoque (D-032): reloj de pared, pausas, fin exacto, medianoche y arranque.
class FocusRulesTest {

    private val min = 60_000L
    private val sec = 1_000L
    private val t0 = 1_800_000_000_000L
    private val dec9 = LocalDate(2026, 12, 9)
    private val dec10 = LocalDate(2026, 12, 10)
    private val dec11 = LocalDate(2026, 12, 11)

    private fun session(planned: Int = 45) = FocusSession("h", dec9, planned, startedAtMillis = t0)

    private fun habit(minutes: Int = 45, pending: PendingHabitChange? = null, cadence: Cadence = Cadence.Days(DayOfWeek.entries.toSet())) =
        HabitWithSchedules(
            Habit("h", "Entrenar", Area.BODY, HabitType.NON_NEGOTIABLE, minutes, LocalDate(2026, 12, 1), pending = pending),
            listOf(HabitSchedule("h", LocalDate(2026, 12, 1), cadence)),
        )

    @Test
    fun `al empezar faltan los minutos previstos y termina a su hora`() {
        val s = session()
        assertThat(s.remaining(t0)).isEqualTo(45 * min)
        assertThat(s.endsAt(t0)).isEqualTo(t0 + 45 * min)
        assertThat(s.isFinished(t0)).isFalse()
        assertThat(s.progress(t0)).isEqualTo(0f)
        assertThat(s.remaining(t0 + 20 * min + 47 * sec)).isEqualTo(24 * min + 13 * sec)
    }

    @Test
    fun `el fin es exacto y despues no baja de cero`() {
        val s = session()
        assertThat(s.isFinished(t0 + 45 * min - 1)).isFalse()
        assertThat(s.isFinished(t0 + 45 * min)).isTrue()
        assertThat(s.remaining(t0 + 45 * min)).isEqualTo(0)
        assertThat(s.remaining(t0 + 3 * 60 * min)).isEqualTo(0)
        assertThat(s.progress(t0 + 3 * 60 * min)).isEqualTo(1f)
        assertThat(s.elapsedMinutes(t0 + 3 * 60 * min)).isEqualTo(45)
    }

    @Test
    fun `en pausa no baja y el final se retrasa con cada segundo de pausa`() {
        val paused = session().pause(t0 + 10 * min)
        assertThat(paused.isPaused).isTrue()
        assertThat(paused.remaining(t0 + 10 * min)).isEqualTo(35 * min)
        assertThat(paused.remaining(t0 + 30 * min)).isEqualTo(35 * min)
        assertThat(paused.endsAt(t0 + 30 * min)).isEqualTo(t0 + 65 * min)

        val resumed = paused.resume(t0 + 30 * min)
        assertThat(resumed.isPaused).isFalse()
        assertThat(resumed.pausedTotalMillis).isEqualTo(20 * min)
        assertThat(resumed.endsAt(t0 + 31 * min)).isEqualTo(t0 + 65 * min)
        assertThat(resumed.isFinished(t0 + 65 * min)).isTrue()
    }

    @Test
    fun `varias pausas se suman`() {
        val s = session(30)
            .pause(t0 + 5 * min).resume(t0 + 8 * min) // 3 min
            .pause(t0 + 10 * min).resume(t0 + 20 * min) // 10 min
        assertThat(s.pausedTotalMillis).isEqualTo(13 * min)
        assertThat(s.endsAt(t0 + 25 * min)).isEqualTo(t0 + 43 * min)
        assertThat(s.elapsedMinutes(t0 + 25 * min)).isEqualTo(12)
    }

    @Test
    fun `pausar dos veces o seguir sin pausa no cambia nada`() {
        val paused = session().pause(t0 + min)
        assertThat(paused.pause(t0 + 5 * min)).isEqualTo(paused)
        assertThat(session().resume(t0 + min)).isEqualTo(session())
    }

    @Test
    fun `cumplido el tiempo no se pausa`() {
        val s = session(1)
        assertThat(s.pause(t0 + 2 * min)).isEqualTo(s)
    }

    @Test
    fun `la app muere y vuelve - la sesion guardada sigue donde debe`() {
        // Lo único que se guarda son los campos: al volver, el reloj de pared manda.
        val saved = session().pause(t0 + 10 * min).resume(t0 + 12 * min)
        val restored = saved.copy()
        assertThat(restored.remaining(t0 + 40 * min)).isEqualTo(7 * min)
        // Murió en pausa: sigue en pausa con lo mismo.
        val pausedSaved = session().pause(t0 + 10 * min)
        assertThat(pausedSaved.copy().remaining(t0 + 90 * min)).isEqualTo(35 * min)
    }

    @Test
    fun `si el reloj retrocede antes del inicio no hay tiempo corrido`() {
        val s = session()
        assertThat(s.elapsed(t0 - 5 * min)).isEqualTo(0)
        // Lo que falta sale del mismo fin que la notificación y la alarma: 5 min más.
        assertThat(s.remaining(t0 - 5 * min)).isEqualTo(50 * min)
        assertThat(s.endsAt(t0 - 5 * min) - (t0 - 5 * min)).isEqualTo(50 * min)
        assertThat(s.pause(t0 + min).resume(t0).pausedTotalMillis).isEqualTo(0)
    }

    @Test
    fun `+5 MIN tras cumplirse cuenta desde ahora`() {
        val s = session(45)
        val extended = s.extend(t0 + 60 * min)
        assertThat(extended.plannedMinutes).isEqualTo(50)
        assertThat(extended.remaining(t0 + 60 * min)).isEqualTo(5 * min)
        assertThat(extended.endsAt(t0 + 60 * min)).isEqualTo(t0 + 65 * min)
        // Antes de cumplirse solo suma 5.
        assertThat(s.extend(t0 + 10 * min).remaining(t0 + 10 * min)).isEqualTo(40 * min)
    }

    @Test
    fun `los minutos corridos se redondean hacia abajo`() {
        assertThat(session().elapsedMinutes(t0 + 18 * min + 59 * sec)).isEqualTo(18)
        assertThat(session().elapsedMinutes(t0 + 30 * sec)).isEqualTo(0)
    }

    @Test
    fun `una sesion necesita minutos y pausas validos`() {
        assertThrows(IllegalArgumentException::class.java) { session(0) }
        assertThrows(IllegalArgumentException::class.java) { FocusSession("h", dec9, 10, t0, pausedTotalMillis = -1) }
    }

    @Test
    fun `se empieza solo hoy, si toca, si no esta hecho y si no hay otra sesion`() {
        val item = habit()
        assertThat(checkFocusStart(item, dec9, dec9, emptyList(), null)).isEqualTo(FocusCheck.OK)
        assertThat(checkFocusStart(item, dec9, dec9, emptyList(), session())).isEqualTo(FocusCheck.BUSY)
        val log = HabitLog("h", dec9, 45, Area.BODY)
        assertThat(checkFocusStart(item, dec9, dec9, listOf(log), null)).isEqualTo(FocusCheck.LOGGED)
        // Un registro de otro día no cuenta.
        assertThat(checkFocusStart(item, dec10, dec10, listOf(log), null)).isEqualTo(FocusCheck.OK)
        assertThat(checkFocusStart(item, dec9, dec10, emptyList(), null)).isEqualTo(FocusCheck.NOT_TODAY)
        assertThat(checkFocusStart(null, dec9, dec9, emptyList(), null)).isEqualTo(FocusCheck.NOT_DUE)
        val mondays = habit(cadence = Cadence.Days(setOf(DayOfWeek.MONDAY)))
        assertThat(checkFocusStart(mondays, dec9, dec9, emptyList(), null)).isEqualTo(FocusCheck.NOT_DUE)
    }

    @Test
    fun `los minutos son los efectivos del dia, o 1 en depuracion`() {
        val item = habit(45)
        assertThat(focusMinutes(item, null, dec9, oneMinute = false)).isEqualTo(45)
        assertThat(focusMinutes(item, DayPlan("h", dec9, minutes = 90), dec9, oneMinute = false)).isEqualTo(90)
        assertThat(focusMinutes(item, DayPlan("h", dec9, minutes = 90), dec9, oneMinute = true)).isEqualTo(FOCUS_DEBUG_MINUTES)
        // Un cambio preparado ya vigente cuenta (D-031).
        val prepared = habit(45, PendingHabitChange(from = dec9, minutes = 30))
        assertThat(focusMinutes(prepared, null, dec9, oneMinute = false)).isEqualTo(30)
        assertThat(focusMinutes(prepared, null, LocalDate(2026, 12, 8), oneMinute = false)).isEqualTo(45)

        val s = newFocusSession(item, null, dec9, t0, oneMinute = false, id = "s1")
        assertThat(s).isEqualTo(FocusSession("h", dec9, 45, t0, id = "s1"))
    }

    @Test
    fun `cruzar la medianoche registra en el dia de la sesion mientras su ventana siga abierta`() {
        val item = habit()
        val s = FocusSession("h", dec9, 45, t0)
        assertThat(checkFocusLog(item, s, dec9, emptySet())).isEqualTo(LogCheck.OK)
        // Pasada la medianoche: aún vale (ayer abierto, D-016).
        assertThat(checkFocusLog(item, s, dec10, emptySet())).isEqualTo(LogCheck.OK)
        // Con la revisión de ayer confirmada, o dos días después, ya no.
        assertThat(checkFocusLog(item, s, dec10, setOf(dec9))).isEqualTo(LogCheck.DAY_CLOSED_BY_REVIEW)
        assertThat(checkFocusLog(item, s, dec11, emptySet())).isEqualTo(LogCheck.OUT_OF_WINDOW)
    }
}
