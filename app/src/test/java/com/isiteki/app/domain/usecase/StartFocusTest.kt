package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.repository.FocusEvent
import com.isiteki.app.domain.rules.FocusCheck
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeFocusNotifier
import com.isiteki.app.testing.FakeFocusRepository
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

// `EMPEZAR` del aviso de un hábito y «Solo hoy» (D-032): mismas comprobaciones, una sesión a la vez.
class StartFocusTest {
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val focus = FakeFocusRepository()
    private val notifier = FakeFocusNotifier()
    private val start = StartFocus(repos.journal, repos.plan, focus, notifier, dates)

    private suspend fun seed(): String {
        repos.profile.completeOnboarding(onboardingInput())
        return repos.habit.observeHabits().first().single().habit.id
    }

    @Test
    fun `empieza el enfoque del habito de hoy y lo notifica`() = runTest {
        val id = seed()
        assertThat(start.start(id, dec(9))).isEqualTo(FocusCheck.OK)
        assertThat(focus.session.value?.habitId).isEqualTo(id)
        assertThat(focus.session.value?.date).isEqualTo(dec(9))
        assertThat(notifier.events).containsExactly(FocusEvent.STARTED to "Entrenar")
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
        val running = FocusSession("otro", dec(9), 10, 1_000L)
        focus.session.value = running
        assertThat(start.start(id, dec(9))).isEqualTo(FocusCheck.BUSY)
        assertThat(focus.session.value).isEqualTo(running)
        assertThat(notifier.events).isEmpty()
    }

    @Test
    fun `un aviso de otro dia o un habito ya hecho no empiezan`() = runTest {
        val id = seed()
        assertThat(start.start(id, dec(8))).isEqualTo(FocusCheck.NOT_TODAY)
        repos.log.setDone(id, dec(9), true)
        assertThat(start.start(id, dec(9))).isEqualTo(FocusCheck.LOGGED)
        assertThat(focus.session.value).isNull()
    }
}
