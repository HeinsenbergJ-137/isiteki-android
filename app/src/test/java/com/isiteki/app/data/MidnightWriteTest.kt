package com.isiteki.app.data

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.ReviewDraft
import com.isiteki.app.domain.repository.ReviewResult
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.ReviewAvailability
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

// Medianoche a mitad de una escritura de progreso (corrección de Codex, segunda pasada de la Fase 8):
// una sola fecha para validar, evaluar los hitos y escribir, y la ventana revalidada con el reloj
// como **última** operación antes de confirmar. El reloj falso salta al día 3 tras la lectura k.
class MidnightWriteTest {

    /** Perfil del día 1 con un hábito diario; el reloj, en el día 2 (ayer sigue abierto). */
    private class World {
        val db = FakeDatabase()
        val dates = FakeDateProvider(dec(1))
        val repos = db.repositories(dates)
        lateinit var habit: String

        suspend fun setUp(): World = apply {
            repos.profile.completeOnboarding(onboardingInput())
            habit = repos.habit.observeHabits().first().single().habit.id
            dates.set(dec(2))
        }
    }

    /** Lecturas del reloj que hace [op] sin medianoche. */
    private suspend fun readsOf(op: suspend World.() -> Unit): Int {
        val w = World().setUp()
        val before = w.dates.dateReads
        w.op()
        return w.dates.dateReads - before
    }

    @Test
    fun `un registro de ayer se deshace entero si la medianoche cae entre dos pasos`() = runTest {
        val op: suspend World.() -> LogResult = { repos.log.setDone(habit, dec(1), done = true) }
        // Una lectura para validar, evaluar y escribir; otra al final para revalidar.
        val reads = readsOf { op() }
        assertThat(reads).isEqualTo(2)
        for (k in 1 until reads) {
            val w = World().setUp()
            w.dates.advanceAfterReads(k, dec(3))
            assertWithMessage("medianoche tras la lectura $k").that(w.op()).isEqualTo(LogResult.Rejected(LogCheck.OUT_OF_WINDOW))
            assertThat(w.db.activeLogs()).isEmpty()
            assertThat(w.db.milestoneSeeds()).isEmpty()
        }
        // Pasada la última lectura, la medianoche ya no deshace nada.
        val w = World().setUp()
        w.dates.advanceAfterReads(reads, dec(3))
        assertThat(w.op()).isEqualTo(LogResult.Ok)
        assertThat(w.db.activeLogs().single().localDate).isEqualTo(dec(1))
    }

    @Test
    fun `una revision de ayer se deshace entera si la medianoche cae entre dos pasos`() = runTest {
        val op: suspend World.() -> ReviewResult = {
            repos.review.confirm(ReviewDraft(dec(1), emptySet(), setOf(habit), 7f, "Bien", mood = 3))
        }
        val reads = readsOf { op() }
        assertThat(reads).isEqualTo(2)
        for (k in 1 until reads) {
            val w = World().setUp()
            w.dates.advanceAfterReads(k, dec(3))
            assertWithMessage("medianoche tras la lectura $k").that(w.op())
                .isEqualTo(ReviewResult.Rejected(ReviewAvailability.EXPIRED))
            assertThat(w.db.reviews.value).isEmpty()
            assertThat(w.db.activeLogs()).isEmpty()
            assertThat(w.db.dayNotes()).isEmpty()
            assertThat(w.db.milestoneSeeds()).isEmpty()
        }
        val w = World().setUp()
        w.dates.advanceAfterReads(reads, dec(3))
        assertThat(w.op()).isEqualTo(ReviewResult.Ok)
        assertThat(w.db.activeLogs().single().localDate).isEqualTo(dec(1))
    }
}
