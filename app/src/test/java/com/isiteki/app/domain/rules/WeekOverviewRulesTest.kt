package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import com.isiteki.app.testing.review
import kotlinx.datetime.LocalDate
import org.junit.Test

/** Pestaña SEMANA de Mes (D-040). 2026-12-07 es lunes. */
class WeekOverviewRulesTest {

    private fun facts(
        habits: List<HabitWithSchedules>,
        logs: List<HabitLog> = emptyList(),
        today: LocalDate = dec(
            9,
        ),
        start: LocalDate = NOV30,
    ) =
        MonthFacts(habits, logs, emptyList(), emptyList(), today, start)

    @Test
    fun `cumplimientos que faltan para el 70 por ciento`() {
        assertThat(neededToCount(WeekCompletion(done = 3, expected = 10, anyLog = true))).isEqualTo(4)
        assertThat(neededToCount(WeekCompletion(done = 7, expected = 10, anyLog = true))).isEqualTo(0)
        assertThat(neededToCount(WeekCompletion(done = 0, expected = 3, anyLog = false))).isEqualTo(3)
        assertThat(neededToCount(WeekCompletion(done = 0, expected = 0, anyLog = false))).isNull()
    }

    @Test
    fun `compromisos - primero lo que falta, semanal en semana parcial con su objetivo exigible`() {
        val daily = habit("h1")
        val late = habit("h2", createdOn = dec(10), timesPerWeek = 3) // existe de jueves a domingo: ⌈3 × 4 / 7⌉ = 2
        val met = habit("h3", timesPerWeek = 1)
        val week =
            weekOverview(dec(7), facts(listOf(daily, late, met), listOf(logOf(daily, dec(7)), logOf(daily, dec(8)), logOf(met, dec(8)))))
        assertThat(week.commitments.map { it.habitId }).containsExactly("h1", "h2", "h3").inOrder()
        with(week.commitments[0]) {
            assertThat(done to target).isEqualTo(2 to 7)
            assertThat(cells.take(3)).containsExactly(MonthCell.DONE, MonthCell.DONE, MonthCell.PENDING).inOrder()
            assertThat(cells[3]).isEqualTo(MonthCell.FUTURE)
        }
        with(week.commitments[1]) {
            assertThat(done to target).isEqualTo(0 to 2)
            assertThat(weekly && this.partial).isTrue()
        }
        assertThat(week.commitments[2].missing).isFalse()
        // 2 + 0 + 1 de 7 + 2 + 1 = 3 de 10: faltan 4.
        assertThat(week.needed).isEqualTo(4)
        assertThat(weekNextStep(week)).isEqualTo("Con 4 hábitos más, esta semana cuenta.")
    }

    @Test
    fun `una marca semanal de mas suma minutos pero no pasa del objetivo`() {
        val w = habit("w", timesPerWeek = 1)
        val week = weekOverview(dec(7), facts(listOf(w), listOf(logOf(w, dec(7)), logOf(w, dec(8)))))
        assertThat(week.commitments.single().let { it.done to it.target }).isEqualTo(1 to 1)
        assertThat(week.minutes).isEqualTo(60)
    }

    @Test
    fun `semana que cruza de mes - sus siete dias, de noviembre a diciembre`() {
        val a = habit("a")
        val week = weekOverview(NOV30, facts(listOf(a), (1..6).map { logOf(a, dec(it)) }))
        assertThat(week.days.map { it.date }).containsExactlyElementsIn(weekDays(NOV30)).inOrder()
        assertThat(week.days.first().kind).isEqualTo(DayHeatKind.EMPTY)
        assertThat(week.state).isEqualTo(WeekState.COUNTED)
        assertThat(weekNextStep(week)).isEqualTo("Semana contada.")
    }

    @Test
    fun `semana que cruza de año`() {
        val monday = LocalDate(2026, 12, 28)
        val a = habit("a")
        val week = weekOverview(monday, facts(listOf(a), listOf(logOf(a, LocalDate(2027, 1, 1))), today = LocalDate(2027, 1, 2)))
        assertThat(week.days.last().date).isEqualTo(LocalDate(2027, 1, 3))
        assertThat(week.days.map { it.kind }.count { it == DayHeatKind.FULL }).isEqualTo(1)
        assertThat(week.state).isEqualTo(WeekState.CURRENT)
    }

    @Test
    fun `primera semana con la app - lo anterior rayado y no se puede ir mas atras`() {
        val a = habit("a", createdOn = dec(9))
        val f = facts(listOf(a), today = dec(9), start = dec(9))
        assertThat(firstWeek(f)).isEqualTo(dec(7))
        val week = weekOverview(dec(7), f)
        assertThat(week.days.take(2).map { it.kind }).containsExactly(DayHeatKind.BEFORE_APP, DayHeatKind.BEFORE_APP)
        assertThat(previousWeek(dec(7))).isEqualTo(NOV30)
    }

    @Test
    fun `linea de la semana - actual que ya cuenta, pasada no contada y sin nada esperado`() {
        val a = habit("a")
        val all = (7..13).map { logOf(a, dec(it)) }
        val counted = weekOverview(dec(7), facts(listOf(a), all.take(6), today = dec(13)))
        assertThat(weekNextStep(counted)).isEqualTo("Esta semana cuenta. Vas al 85 %.")
        val notCounted = weekOverview(dec(7), facts(listOf(a), all.take(2), today = dec(15)))
        assertThat(weekNextStep(notCounted)).isEqualTo("Semana no contada.")
        assertThat(weekNextStep(weekOverview(dec(7), facts(emptyList())))).isNull()
    }

    @Test
    fun `revisada ayer - la semana cuenta lo cerrado igual que weekCompletion`() {
        val a = habit("a")
        val f = MonthFacts(listOf(a), listOf(logOf(a, dec(7))), emptyList(), listOf(review(dec(8))), dec(9), NOV30)
        assertThat(weekOverview(dec(7), f).completion).isEqualTo(weekCompletion(listOf(a), f.earned, dec(7)))
    }
}
