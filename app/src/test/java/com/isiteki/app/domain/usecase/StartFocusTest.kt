package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.rules.FocusCheck
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeFocusRepository
import com.isiteki.app.testing.FocusKit
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

// `EMPEZAR` del aviso de un hábito y «Solo hoy» (D-032): mismas comprobaciones, una sesión a la vez.
class StartFocusTest {
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val focus = FakeFocusRepository()
    private val kit = FocusKit(focus, repos, dates)
    private val start = kit.start

    private suspend fun seed(): String {
        repos.profile.completeOnboarding(onboardingInput())
        return repos.habit.observeHabits().first().single().habit.id
    }

    @Test
    fun `empieza el enfoque del habito de hoy y lo publica`() = runTest {
        val id = seed()
        assertThat(start.start(id, dec(9))).isEqualTo(FocusCheck.OK)
        val session = focus.session.value!!
        assertThat(session.habitId).isEqualTo(id)
        assertThat(session.date).isEqualTo(dec(9))
        assertThat(session.revision).isEqualTo(0)
        assertThat(kit.poster.ongoing?.title).isEqualTo("Entrenar")
        assertThat(kit.poster.ongoingRef).isEqualTo(session.ref)
    }

    @Test
    fun `cada sesion tiene su propio id`() = runTest {
        val id = seed()
        start.start(id)
        val first = focus.session.value!!
        kit.sync.close(first.id)
        start.start(id)
        assertThat(focus.session.value!!.id).isNotEqualTo(first.id)
        assertThat(first.id).isNotEmpty()
    }

    @Test
    fun `con fecha simulada la sesion vive en el reloj real y se registra en el dia simulado`() = runTest {
        val id = seed()
        dates.set(dec(12))
        dates.simulatedShiftMillis = 3 * 24 * 60 * 60_000L
        dates.millis = 5_000L
        assertThat(start.start(id)).isEqualTo(FocusCheck.OK)
        val session = focus.session.value!!
        assertThat(session.date).isEqualTo(dec(12))
        assertThat(session.startedAtMillis).isLessThan(6_000L)
    }

    @Test
    fun `con otra sesion no empieza nada y abre la que corre`() = runTest {
        val id = seed()
        val running = FocusSession("otro", dec(9), 10, 1_000L, id = "s0")
        focus.session.value = running
        assertThat(start.start(id, dec(9))).isEqualTo(FocusCheck.BUSY)
        assertThat(focus.session.value).isEqualTo(running)
        assertThat(kit.poster.calls).isEmpty()
    }

    @Test
    fun `un aviso de otro dia o un habito ya hecho no empiezan`() = runTest {
        val id = seed()
        assertThat(start.start(id, dec(8))).isEqualTo(FocusCheck.NOT_TODAY)
        repos.log.setDone(id, dec(9), true)
        assertThat(start.start(id, dec(9))).isEqualTo(FocusCheck.LOGGED)
        assertThat(focus.session.value).isNull()
    }

    @Test
    fun `si el dia cambia mientras empieza, no guarda una sesion de ayer`() = runTest {
        val id = seed()
        // La medianoche cae justo después de leer «hoy» para la comprobación inicial.
        dates.advanceAfterReads(1, dec(10))
        assertThat(start.start(id, dec(9))).isEqualTo(FocusCheck.NOT_TODAY)
        assertThat(focus.session.value).isNull()
        assertThat(kit.poster.calls).isEmpty()
    }

    @Test
    fun `si el habito se registra mientras empieza, no empieza`() = runTest {
        val id = seed()
        focus.beforeStartCommit = { repos.log.markDone(id, dec(9)) }
        assertThat(start.start(id)).isEqualTo(FocusCheck.LOGGED)
        assertThat(focus.session.value).isNull()
        assertThat(kit.alarm.scheduled).isNull()
    }

    @Test
    fun `abrir la app mientras empieza una sesion no la limpia`() = runTest {
        val id = seed()
        val gate = CompletableDeferred<Unit>()
        focus.beforeStartCommit = { gate.await() }
        launch { start.start(id) }
        runCurrent()
        // El arranque está a medias (aún sin sesión guardada) y la app se abre.
        launch { kit.sync.republish() }
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()

        assertThat(focus.session.value).isNotNull()
        assertThat(kit.poster.ongoing).isNotNull()
        assertThat(kit.alarm.scheduled).isNotNull()
        // `republish` esperó su turno: vio la sesión nueva y nunca limpió.
        assertThat(kit.poster.calls).doesNotContain("cancelOngoing")
    }
}
