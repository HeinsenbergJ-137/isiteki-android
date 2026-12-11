package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import com.isiteki.app.testing.review
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Test

/** Línea del sistema, sueño y comparación con el mes anterior (D-040). */
class MonthInsightRulesTest {

    private val dec2026 = YearMonth(2026, 12)
    private fun nov(day: Int) = LocalDate(2026, 11, day)

    private fun facts(
        habits: List<HabitWithSchedules>,
        logs: List<HabitLog>,
        today: LocalDate = dec(10),
        start: LocalDate = nov(1),
        reviews: List<MorningReview> = emptyList(),
    ) = MonthFacts(habits, logs, emptyList(), reviews, today, start)

    private val daily = habit("a", createdOn = nov(1))
    private val halfOfNovember = (1..30 step 2).map { logOf(daily, nov(it)) }

    // ---- monthNextStep y weekNextStep ----

    @Test
    fun `linea del mes - cuanto llevas hoy y lo que falta para que la semana cuente, y cambia al completar el dia`() {
        val week = listOf(7, 8).map { logOf(daily, dec(it)) } // hoy es el jueves 10; el 9 sigue abierto
        assertThat(monthNextStep(dec2026, facts(listOf(daily), week)))
            .isEqualTo("Hoy llevas 0 de 1. Con 3 hábitos más, esta semana cuenta.")
        assertThat(monthNextStep(dec2026, facts(listOf(daily), week + logOf(daily, dec(10)))))
            .isEqualTo("Día completo hoy. Con 2 hábitos más, esta semana cuenta.")
    }

    @Test
    fun `linea del mes - con la semana ya contada dice su porcentaje`() {
        val f = facts(listOf(daily), (7..12).map { logOf(daily, dec(it)) }, today = dec(12))
        assertThat(monthNextStep(dec2026, f)).startsWith("Día completo hoy. Esta semana cuenta. Vas al ")
    }

    @Test
    fun `linea de la semana - nunca promete lo imposible - ayer abierto suma, ayer cerrado por la revision no`() {
        val logs = (7..9).map { logOf(daily, dec(it)) } // domingo 13: faltan 2 para el 70 %
        val open = weekOverview(dec(7), facts(listOf(daily), logs, today = dec(13)))
        assertThat(open.reachable).isEqualTo(2) // el sábado 12 (abierto) y hoy
        assertThat(weekNextStep(open)).isEqualTo("Con 2 hábitos más, esta semana cuenta.")
        val closed = weekOverview(dec(7), facts(listOf(daily), logs, today = dec(13), reviews = listOf(review(dec(12)))))
        assertThat(closed.reachable).isEqualTo(1)
        assertThat(weekNextStep(closed)).isEqualTo("Hoy puedes marcar 1 hábito.")
        // En Mes no se repite «Hoy…»: basta con lo de hoy.
        assertThat(monthNextStep(dec2026, facts(listOf(daily), logs, today = dec(13), reviews = listOf(review(dec(12))))))
            .isEqualTo("Hoy llevas 0 de 1.")
    }

    @Test
    fun `linea de la semana - si ya no llega y hoy no queda nada, el siguiente paso es el lunes`() {
        val f = facts(listOf(daily), listOf(logOf(daily, dec(13))), today = dec(13), reviews = listOf(review(dec(12))))
        assertThat(weekNextStep(weekOverview(dec(7), f))).isEqualTo("El lunes empieza otra semana.")
    }

    @Test
    fun `linea del mes - mes pasado o sin nada, no se muestra`() {
        val f = facts(listOf(daily), halfOfNovember)
        assertThat(monthNextStep(YearMonth(2026, 11), f)).isNull()
        assertThat(monthNextStep(dec2026, facts(emptyList(), emptyList()))).isNull()
    }

    // ---- sleepInsight ----

    /** Noches del 2 al 13 (revisiones del 1 al 12): 6 de 8 h con todo hecho y 6 de 5 h con la mitad. */
    private fun sleepFacts(goodNights: Int = 6, badNights: Int = 6, badLogged: Int = 3): MonthFacts {
        val reviews = (1..goodNights).map { review(dec(it), 8f) } +
            (goodNights + 1..goodNights + badNights).map { review(dec(it), 5f) }
        val goodDays = (2..goodNights + 1).map { dec(it) }
        val badDays = (goodNights + 2..goodNights + badNights + 1).map { dec(it) }
        val logs = (goodDays + badDays.take(badLogged)).map { logOf(daily, it) }
        return facts(listOf(daily), logs, today = dec(20), reviews = reviews)
    }

    @Test
    fun `sueño - con datos suficientes da los dos porcentajes`() {
        val insight = sleepInsight(dec2026.days, sleepFacts())!!
        assertThat(insight).isEqualTo(SleepInsight(enough = 100, less = 50))
        assertThat(sleepInsightText(insight)).isEqualTo("Cuando duermes 7 h o más cumples el 100 %. Con menos, el 50 %.")
    }

    @Test
    fun `sueño con pocos datos - menos de 10 noches, menos de 3 en un grupo o menos de 5 puntos, nada`() {
        assertThat(sleepInsight(dec2026.days, sleepFacts(goodNights = 5, badNights = 4))).isNull()
        assertThat(sleepInsight(dec2026.days, sleepFacts(goodNights = 10, badNights = 2, badLogged = 0))).isNull()
        assertThat(sleepInsight(dec2026.days, sleepFacts(badLogged = 6))).isNull()
    }

    @Test
    fun `sueño - media de las noches`() {
        assertThat(sleepAverage(dec2026.days, sleepFacts())).isEqualTo(6.5f)
        assertThat(sleepAverage(dec2026.days, facts(listOf(daily), emptyList()))).isNull()
    }

    // ---- monthVsPrevious ----

    @Test
    fun `frente al mes anterior - horas al mismo dia del mes y puntos`() {
        val f = facts(listOf(daily), (1..30).map { logOf(daily, nov(it)) } + (1..9).map { logOf(daily, dec(it)) })
        val c = monthVsPrevious(dec2026, f)!!
        assertThat(c.previous).isEqualTo(YearMonth(2026, 11))
        assertThat(c.minutes to c.previousMinutes).isEqualTo(270L to 300L)
        assertThat(minutesDiffText(c)).isEqualTo("−30 min")
        assertThat(pointsText(c)).isEqualTo("igual")
    }

    @Test
    fun `frente al mes anterior - un mes pasado se compara entero y el 31 contra el 30`() {
        val f =
            facts(
                listOf(daily),
                (1..30).map {
                    logOf(daily, nov(it))
                } + (1..31).map { logOf(daily, dec(it)) },
                today = LocalDate(2027, 1, 5),
            )
        val c = monthVsPrevious(dec2026, f)!!
        assertThat(c.minutes - c.previousMinutes).isEqualTo(30L)
        assertThat(minutesDiffText(c)).isEqualTo("+30 min")
    }

    @Test
    fun `frente al mes anterior - sin datos no se muestra`() {
        assertThat(monthVsPrevious(dec2026, facts(listOf(daily), listOf(logOf(daily, dec(2))), start = dec(1)))).isNull()
    }
}
