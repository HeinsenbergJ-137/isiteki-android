package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.repository.FocusAction
import com.isiteki.app.domain.rules.FOCUS_EXTEND_MINUTES
import com.isiteki.app.domain.rules.FocusCommand
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.habitDoneText
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeFocusRepository
import com.isiteki.app.testing.FocusKit
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

// Coordinador del enfoque (D-032, etapa 2 y revisión de Codex): notificación fijada, alarma de fin y
// eventos caducados, con fakes de Android.
class FocusSyncTest {
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val focus = FakeFocusRepository()
    private val kit = FocusKit(focus, repos, dates)
    private val sync = kit.sync
    private val poster = kit.poster
    private val alarm = kit.alarm
    private val min = 60_000L
    private val t0 = 1_800_000_000_000L
    private val end = t0 + 30 * min

    /** «Entrenar» con una sesión `s1` de 30 min que empieza en [t0]. Devuelve la sesión. */
    private suspend fun seed(): FocusSession {
        repos.profile.completeOnboarding(onboardingInput())
        val id = repos.habit.observeHabits().first().single().habit.id
        return FocusSession(id, dec(9), 30, t0, id = "s1").also { focus.session.value = it }
    }

    private fun at(millis: Long) {
        // El reloj falso suma 1 ms en cada lectura: se deja justo antes.
        dates.millis = millis - 1
    }

    @Test
    fun `al abrir publica la notificacion fijada y programa el fin de esa version`() = runTest {
        val s = seed()
        at(t0)
        sync.republish()
        assertThat(poster.ongoing?.text).isEqualTo("Enfoque · termina a las 08:30")
        assertThat(poster.ongoingRef).isEqualTo(s.ref)
        assertThat(alarm.scheduled).isEqualTo(end to s.ref)
    }

    @Test
    fun `con fecha simulada la alarma va al fin real de la sesion`() = runTest {
        val s = seed()
        dates.simulatedShiftMillis = 3 * 24 * 60 * min
        at(t0)
        sync.republish()
        assertThat(alarm.scheduled).isEqualTo(end to s.ref)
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
        assertThat(sync.handle(FocusAction.PAUSE, s.ref, "REAL")).isTrue()
        val paused = focus.session.value!!
        assertThat(paused.isPaused).isTrue()
        assertThat(paused.revision).isEqualTo(1)
        assertThat(poster.ongoing?.text).isEqualTo("En pausa · quedan 20 min")
        assertThat(alarm.scheduled).isNull()

        at(t0 + 15 * min)
        sync.handle(FocusAction.RESUME, paused.ref, "REAL")
        assertThat(focus.session.value?.isPaused).isFalse()
        // 5 min de pausa: termina 5 min más tarde.
        assertThat(alarm.scheduled).isEqualTo(end + 5 * min to focus.session.value!!.ref)
    }

    @Test
    fun `dos PAUSAR seguidos con la misma version dejan la sesion en pausa`() = runTest {
        val s = seed()
        at(t0 + 10 * min)
        sync.handle(FocusAction.PAUSE, s.ref, "REAL")
        assertThat(sync.handle(FocusAction.PAUSE, s.ref, "REAL")).isFalse()
        assertThat(focus.session.value!!.isPaused).isTrue()
    }

    @Test
    fun `dos +5 MIN sobre el mismo fin suman 5, no 10`() = runTest {
        val s = seed()
        at(end + 2 * min)
        sync.command(s.ref, FocusCommand.EXTEND)
        sync.command(s.ref, FocusCommand.EXTEND)
        assertThat(focus.session.value!!.plannedMinutes).isEqualTo(30 + FOCUS_EXTEND_MINUTES)
        assertThat(alarm.scheduled?.first).isEqualTo(end + 7 * min)
        assertThat(poster.end).isNull()
    }

    @Test
    fun `la alarma de fin sustituye la fijada por el aviso que suena`() = runTest {
        val s = seed()
        at(t0)
        sync.republish()
        at(end)
        assertThat(sync.handle(FocusAction.END, s.ref, "REAL")).isTrue()
        assertThat(poster.ongoing).isNull()
        assertThat(poster.end).isEqualTo("Entrenar" to true)
        assertThat(poster.endRef).isEqualTo(s.ref)
    }

    @Test
    fun `una alarma de otros datos o de una version anterior no hace nada`() = runTest {
        val s = seed()
        at(end)
        assertThat(sync.handle(FocusAction.END, s.ref, "TEST")).isFalse()
        assertThat(poster.end).isNull()

        // `+5 MIN` antes del fin desde otra pantalla: la alarma antigua caducó.
        focus.session.value = s.extend(end - min).copy(revision = 1)
        at(end)
        assertThat(sync.handle(FocusAction.END, s.ref, "REAL")).isFalse()
        assertThat(poster.calls).isEmpty()
        assertThat(alarm.scheduled).isNull()
    }

    @Test
    fun `una alarma adelantada de la version en curso reprograma el fin`() = runTest {
        val s = seed()
        at(end - min)
        sync.handle(FocusAction.END, s.ref, "REAL")
        assertThat(poster.end).isNull()
        assertThat(alarm.scheduled).isEqualTo(end to s.ref)
    }

    @Test
    fun `HECHO desde el aviso registra por la ruta de siempre y cierra la sesion`() = runTest {
        val s = seed()
        at(end)
        sync.handle(FocusAction.END, s.ref, "REAL")
        assertThat(sync.handle(FocusAction.DONE, s.ref, "REAL")).isTrue()
        val log = db.activeLogs().single()
        assertThat(log.localDate).isEqualTo(dec(9))
        assertThat(focus.session.value).isNull()
        assertThat(poster.endResult).isEqualTo("Entrenar" to habitDoneText(log.minutes))
        assertThat(alarm.scheduled).isNull()
    }

    @Test
    fun `un HECHO antiguo no registra ni cierra la sesion nueva del mismo habito`() = runTest {
        val old = seed()
        // La sesión s1 se cerró con NO y empezó otra del mismo hábito.
        sync.close(old.id)
        val fresh = old.copy(id = "s2", startedAtMillis = t0 + 40 * min)
        focus.session.value = fresh
        at(t0 + 41 * min)
        sync.republish()
        poster.calls.clear()

        assertThat(sync.handle(FocusAction.DONE, old.ref, "REAL")).isFalse()
        assertThat(db.activeLogs()).isEmpty()
        assertThat(focus.session.value).isEqualTo(fresh)
        // Sin efectos: ni se quita la notificación ni la alarma de la sesión nueva.
        assertThat(poster.calls).isEmpty()
        assertThat(alarm.scheduled?.second).isEqualTo(fresh.ref)
    }

    @Test
    fun `un boton de otra sesion no cancela la notificacion de la que corre`() = runTest {
        val s = seed()
        at(t0 + min)
        sync.republish()
        poster.calls.clear()
        val stale = s.ref.copy(sessionId = "otra")
        listOf(FocusAction.PAUSE, FocusAction.RESUME, FocusAction.EXTEND, FocusAction.DONE, FocusAction.END).forEach {
            assertThat(sync.handle(it, stale, "REAL")).isFalse()
        }
        assertThat(poster.calls).isEmpty()
        assertThat(alarm.scheduled?.second).isEqualTo(s.ref)
        assertThat(focus.session.value).isEqualTo(s)
    }

    @Test
    fun `HECHO con el dia ya cerrado no registra y lo dice`() = runTest {
        val s = seed()
        dates.set(dec(11))
        sync.handle(FocusAction.DONE, s.ref, "REAL")
        assertThat(db.activeLogs()).isEmpty()
        assertThat(focus.session.value).isNull()
        assertThat(poster.endResult).isEqualTo("Entrenar" to "Ese día ya está cerrado.")
    }

    @Test
    fun `al abrir la app vuelve la notificacion de la sesion, en silencio si ya acabo`() = runTest {
        val s = seed()
        at(t0 + min)
        sync.republish()
        assertThat(poster.ongoingRef).isEqualTo(s.ref)

        at(end + 10 * min)
        sync.republish()
        assertThat(poster.ongoing).isNull()
        assertThat(poster.end).isEqualTo("Entrenar" to false)
    }

    @Test
    fun `quitada la actualizacion en vivo, al reabrir vuelve como notificacion fija normal`() = runTest {
        val s = seed()
        at(t0)
        sync.republish()
        assertThat(poster.ongoing?.promote).isTrue()
        poster.calls.clear()

        assertThat(sync.handle(FocusAction.DISMISSED, s.ref, "REAL")).isTrue()
        // Se anota sin publicar nada.
        assertThat(poster.calls).isEmpty()
        assertThat(focus.session.value!!.liveUpdateDismissed).isTrue()

        at(t0 + min)
        sync.republish()
        assertThat(poster.ongoing?.promote).isFalse()
        // Para el resto de la sesión, también tras pausar.
        sync.command(focus.session.value!!.ref, FocusCommand.PAUSE)
        assertThat(poster.ongoing?.promote).isFalse()
    }

    @Test
    fun `quitar la actualizacion en vivo de otra sesion no cambia la que corre`() = runTest {
        val s = seed()
        assertThat(sync.handle(FocusAction.DISMISSED, s.ref.copy(sessionId = "otra"), "REAL")).isFalse()
        assertThat(focus.session.value).isEqualTo(s)
    }

    @Test
    fun `sin sesion no queda nada publicado ni programado`() = runTest {
        seed()
        at(t0)
        sync.republish()
        focus.session.value = null
        sync.republish()
        assertThat(poster.ongoing).isNull()
        assertThat(alarm.scheduled).isNull()
    }
}
