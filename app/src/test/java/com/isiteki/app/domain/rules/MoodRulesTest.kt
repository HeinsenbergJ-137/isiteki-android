package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Test

class MoodRulesTest {

    /** Revisión hecha la mañana de [day] (revisa el día anterior) con ánimo [mood]. */
    private fun moodOn(day: LocalDate, mood: Int?) = MorningReview(reviewedDate = day.previousDay(), sleepHours = null, mood = mood)

    @Test
    fun `animo valido de 1 a 5 y bajo 1 o 2`() {
        assertThat((0..6).filter { isValidMood(it) }).containsExactly(1, 2, 3, 4, 5).inOrder()
        assertThat(isValidMood(null)).isFalse()
        assertThat((1..5).filter { isLowMood(it) }).containsExactly(1, 2)
    }

    @Test
    fun `el dia del animo es la manana de la revision`() {
        assertThat(moodDay(moodOn(dec(9), 3))).isEqualTo(dec(9))
    }

    @Test
    fun `dos revisiones seguidas con animo bajo activan 3 dias naturales desde la segunda`() {
        val reviews = listOf(moodOn(dec(7), 2), moodOn(dec(8), 1))
        assertThat(sereneUntil(reviews, dec(7))).isNull()
        assertThat(sereneUntil(reviews, dec(8))).isEqualTo(dec(10))
        assertThat(sereneUntil(reviews, dec(9))).isEqualTo(dec(10))
        assertThat(sereneUntil(reviews, dec(10))).isEqualTo(dec(10))
        // El cuarto día ya no.
        assertThat(sereneUntil(reviews, dec(11))).isNull()
        assertThat(isSerene(reviews, dec(11))).isFalse()
    }

    @Test
    fun `una sola revision baja no activa`() {
        assertThat(sereneUntil(listOf(moodOn(dec(8), 1)), dec(8))).isNull()
        assertThat(sereneUntil(listOf(moodOn(dec(7), 4), moodOn(dec(8), 1)), dec(8))).isNull()
    }

    @Test
    fun `un 3 en medio corta la serie`() {
        val reviews = listOf(moodOn(dec(7), 1), moodOn(dec(8), 3), moodOn(dec(9), 2))
        assertThat(sereneUntil(reviews, dec(9))).isNull()
    }

    @Test
    fun `seguidas son revisiones seguidas aunque falte un dia entre ellas`() {
        val reviews = listOf(moodOn(dec(6), 2), moodOn(dec(8), 2))
        assertThat(sereneUntil(reviews, dec(8))).isEqualTo(dec(10))
    }

    @Test
    fun `revisiones sin animo anteriores a la v8 no cuentan ni cortan`() {
        val reviews = listOf(moodOn(dec(6), 1), moodOn(dec(7), null), moodOn(dec(8), 2))
        assertThat(sereneUntil(reviews, dec(8))).isEqualTo(dec(10))
        assertThat(sereneUntil(listOf(moodOn(dec(7), null), moodOn(dec(8), null)), dec(8))).isNull()
    }

    @Test
    fun `si el animo sigue bajo se renueva desde la nueva revision`() {
        val reviews = listOf(moodOn(dec(7), 2), moodOn(dec(8), 1), moodOn(dec(10), 2))
        assertThat(sereneUntil(reviews, dec(10))).isEqualTo(dec(12))
        assertThat(sereneUntil(reviews, dec(12))).isEqualTo(dec(12))
        assertThat(sereneUntil(reviews, dec(13))).isNull()
    }

    @Test
    fun `un animo mejor no acorta el modo sereno ya activo`() {
        val reviews = listOf(moodOn(dec(7), 2), moodOn(dec(8), 1), moodOn(dec(9), 5))
        assertThat(sereneUntil(reviews, dec(9))).isEqualTo(dec(10))
        assertThat(sereneUntil(reviews, dec(11))).isNull()
    }

    @Test
    fun `una revision con fecha futura no cuenta`() {
        val reviews = listOf(moodOn(dec(8), 1), moodOn(dec(9), 1))
        assertThat(sereneUntil(reviews, dec(8))).isNull()
    }

    // ---- Ánimo bajo sostenido ----

    /** [count] revisiones bajas, una por día, terminando en [last]. */
    private fun lowDays(last: LocalDate, count: Int) = (0 until count).map { moodOn(last.plus(-it, DateTimeUnit.DAY), 2) }

    @Test
    fun `10 revisiones bajas en los ultimos 14 dias es animo bajo sostenido y 9 no`() {
        assertThat(isLowMoodSustained(lowDays(dec(14), 10), dec(14))).isTrue()
        assertThat(isLowMoodSustained(lowDays(dec(14), 9), dec(14))).isFalse()
        // 10 bajas que empiezan hace 14 días: la más antigua cae fuera de la ventana.
        assertThat(isLowMoodSustained(lowDays(NOV30.plus(9, DateTimeUnit.DAY), 10), dec(14))).isFalse()
        assertThat(isLowMoodSustained(lowDays(NOV30.plus(10, DateTimeUnit.DAY), 10), dec(13))).isTrue()
    }

    @Test
    fun `la tarjeta sale una vez por semana`() {
        val reviews = lowDays(dec(14), 12)
        assertThat(showsLowMoodCard(reviews, dec(14), "p", dismissed = emptySet())).isTrue()
        // ENTENDIDO el lunes 14: no vuelve esa semana; la siguiente sí, si sigue bajo.
        val week14 = setOf(LowMoodDismissal("p", dec(14)))
        assertThat(showsLowMoodCard(reviews, dec(14), "p", week14)).isFalse()
        assertThat(showsLowMoodCard(reviews + lowDays(dec(20), 6), dec(20), "p", week14)).isFalse()
        assertThat(showsLowMoodCard(reviews + lowDays(dec(21), 7), dec(21), "p", week14)).isTrue()
        // Lo descartado por otro perfil no cuenta.
        assertThat(showsLowMoodCard(reviews, dec(14), "otro", week14)).isTrue()
    }

    @Test
    fun `una semana ya descartada no vuelve aunque el reloj regrese a ella`() {
        // ENTENDIDO el domingo 13 y otra vez el lunes 14; un cambio de zona horaria vuelve al domingo.
        val reviews = lowDays(dec(14), 12)
        val dismissed = setOf(LowMoodDismissal("p", dec(7)), LowMoodDismissal("p", dec(14)))
        assertThat(showsLowMoodCard(reviews, dec(13), "p", dismissed)).isFalse()
        assertThat(showsLowMoodCard(reviews, dec(14), "p", dismissed)).isFalse()
        // Guardando solo el último lunes, el domingo reaparecería.
        assertThat(showsLowMoodCard(reviews, dec(13), "p", setOf(LowMoodDismissal("p", dec(14))))).isTrue()
    }

    // ---- Por dónde empezar en modo sereno ----

    @Test
    fun `en modo sereno se empieza por el pendiente con menos minutos`() {
        val train = habit("train", minutes = 45)
        val read = habit("read", minutes = 30)
        val walk = habit("walk", minutes = 10)
        val habits = listOf(train, read, walk)
        assertThat(sereneStartHabit(habits, emptyList(), emptyList(), dec(9))?.habit?.id).isEqualTo("walk")
        // Hecho o quitado de hoy no cuenta; el plan del día cambia sus minutos.
        assertThat(sereneStartHabit(habits, listOf(logOf(walk, dec(9))), emptyList(), dec(9))?.habit?.id).isEqualTo("read")
        val skipped = DayPlan("walk", dec(9), skipped = true)
        assertThat(sereneStartHabit(habits, emptyList(), listOf(skipped), dec(9))?.habit?.id).isEqualTo("read")
        val shorter = DayPlan("train", dec(9), minutes = 5)
        assertThat(sereneStartHabit(habits, emptyList(), listOf(shorter), dec(9))?.habit?.id).isEqualTo("train")
        assertThat(sereneStartHabit(habits, habits.map { logOf(it, dec(9)) }, emptyList(), dec(9))).isNull()
    }
}
