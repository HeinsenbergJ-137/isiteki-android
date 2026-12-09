package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.repository.FocusEvent
import com.isiteki.app.domain.rules.FOCUS_EXTEND_MINUTES
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.habitDoneText
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeFocusEndAlarm
import com.isiteki.app.testing.FakeFocusPoster
import com.isiteki.app.testing.FakeFocusRepository
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import org.junit.Test

// Notificación fijada y alarma de fin del enfoque (D-032, etapa 2), con fakes de Android.
class FocusSyncTest {
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val focus = FakeFocusRepository()
    private val poster = FakeFocusPoster()
    private val alarm = FakeFocusEndAlarm()
    private val sync = FocusSync(focus, repos.journal, repos.log, poster, alarm, dates, { TimeZone.UTC }, mode = "REAL")
    private val min = 60_000L
    private val t0 = 1_800_000_000_000L
    private val end = t0 + 30 * min

    /** «Entrenar» con una sesión de 30 min que empieza en [t0]. Devuelve la sesión. */
    private suspend fun seed(): FocusSession {
        repos.profile.completeOnboarding(onboardingInput())
        val id = repos.habit.observeHabits().first().single().habit.id
        return FocusSession(id, dec(9), 30, t0).also { focus.session.value = it }
    }

    private fun at(millis: Long) {
        // El reloj falso suma 1 ms en cada lectura: se deja justo antes.
        dates.millis = millis - 1
    }

    @Test
    fun `al empezar publica la notificacion fijada y programa el fin`() = runTest {
        val s = seed()
        at(t0)
        sync.onFocus(FocusEvent.STARTED, s, "Entrenar")
        assertThat(poster.ongoing?.text).isEqualTo("Enfoque · termina a las 08:30")
        assertThat(alarm.scheduled).isEqualTo(Triple(end, s.habitId, end))
    }

    @Test
    fun `con fecha simulada la alarma va al fin real de la sesion`() = runTest {
        val s = seed()
        dates.simulatedShiftMillis = 3 * 24 * 60 * min
        at(t0)
        sync.onFocus(FocusEvent.STARTED, s, "Entrenar")
        assertThat(alarm.scheduled).isEqualTo(Triple(end, s.habitId, end))
        // Cambiar la fecha simulada no da la sesión por cumplida.
        dates.simulatedShiftMillis = 30 * 24 * 60 * min
        at(t0 + min)
        sync.republish()
        assertThat(poster.end).isNull()
        assertThat(poster.ongoing?.text).isEqualTo("Enfoque · termina a las 08:30")
    }

    @Test
    fun `PAUSAR desde la notificacion para la sesion y cancela la alarma, SEGUIR la reprograma`() = runTest {
        val s = seed()
        at(t0 + 10 * min)
        sync.togglePause(s.habitId)
        assertThat(focus.session.value?.isPaused).isTrue()
        assertThat(poster.ongoing?.text).isEqualTo("En pausa · quedan 20 min")
        assertThat(alarm.scheduled).isNull()

        at(t0 + 15 * min)
        sync.togglePause(s.habitId)
        assertThat(focus.session.value?.isPaused).isFalse()
        // 5 min de pausa: termina 5 min más tarde.
        assertThat(alarm.scheduled).isEqualTo(Triple(end + 5 * min, s.habitId, end + 5 * min))
    }

    @Test
    fun `la alarma de fin sustituye la fijada por el aviso que suena`() = runTest {
        val s = seed()
        at(t0)
        sync.onFocus(FocusEvent.STARTED, s, "Entrenar")
        at(end)
        sync.onAlarm(s.habitId, end, "REAL")
        assertThat(poster.ongoing).isNull()
        assertThat(poster.end).isEqualTo("Entrenar" to true)
    }

    @Test
    fun `una alarma de otros datos o de una sesion cambiada no avisa`() = runTest {
        val s = seed()
        at(end)
        sync.onAlarm(s.habitId, end, "TEST")
        assertThat(poster.end).isNull()

        focus.session.value = s.extend(end - min)
        at(end)
        sync.onAlarm(s.habitId, end, "REAL")
        assertThat(poster.end).isNull()
        // Sigue corriendo: vuelve la fijada con su fin nuevo.
        assertThat(alarm.scheduled?.third).isEqualTo(end + FOCUS_EXTEND_MINUTES * min)
    }

    @Test
    fun `+5 MIN quita el aviso de fin y programa el nuevo final desde ahora`() = runTest {
        val s = seed()
        at(end + 2 * min)
        sync.onFocus(FocusEvent.FINISHED, s, "Entrenar")
        assertThat(poster.end).isNotNull()

        at(end + 2 * min)
        sync.extend(s.habitId)
        assertThat(poster.end).isNull()
        assertThat(poster.ongoing).isNotNull()
        assertThat(alarm.scheduled?.first).isEqualTo(end + 7 * min)
    }

    @Test
    fun `HECHO desde el aviso registra por la ruta de siempre y cierra la sesion`() = runTest {
        val s = seed()
        at(end)
        sync.onAlarm(s.habitId, end, "REAL")
        sync.done(s.habitId)
        val log = db.activeLogs().single()
        assertThat(log.localDate).isEqualTo(dec(9))
        assertThat(focus.session.value).isNull()
        assertThat(poster.endResult).isEqualTo("Entrenar" to habitDoneText(log.minutes))
        assertThat(alarm.scheduled).isNull()
    }

    @Test
    fun `HECHO con el dia ya cerrado no registra y lo dice`() = runTest {
        val s = seed()
        dates.set(dec(11))
        sync.done(s.habitId)
        assertThat(db.activeLogs()).isEmpty()
        assertThat(focus.session.value).isNull()
        assertThat(poster.endResult).isEqualTo("Entrenar" to "Ese día ya está cerrado.")
    }

    @Test
    fun `al abrir la app vuelve la notificacion de la sesion, en silencio si ya acabo`() = runTest {
        val s = seed()
        at(t0 + min)
        sync.republish()
        assertThat(poster.ongoingHabit).isEqualTo(s.habitId)

        at(end + 10 * min)
        sync.republish()
        assertThat(poster.ongoing).isNull()
        assertThat(poster.end).isEqualTo("Entrenar" to false)
    }

    @Test
    fun `sin sesion no queda nada publicado ni programado`() = runTest {
        val s = seed()
        at(t0)
        sync.onFocus(FocusEvent.STARTED, s, "Entrenar")
        focus.session.value = null
        sync.republish()
        assertThat(poster.ongoing).isNull()
        assertThat(alarm.scheduled).isNull()
    }
}
