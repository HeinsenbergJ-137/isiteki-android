package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.junit.Test

// D-028: editar el plan de un día, contar sus avisos y ofrecer el plan de mañana. Hoy = miércoles 2026-12-09.
class PlanDayRulesTest {

    private val today = dec(9)
    private val tomorrow = dec(10)
    private val seven = LocalTime(7, 0)
    private val nine = LocalTime(9, 0)
    private val evening = LocalTime(21, 0)

    private fun HabitWithSchedules.at(time: LocalTime?) = copy(habit = habit.copy(startTime = time))

    // ---- Editar el plan ----

    @Test
    fun `sin hora quita la del habito solo si la tiene`() {
        val blank = DayPlan("h1", today)
        val timed = habit().at(seven).habit
        assertThat(planWithTime(blank, timed, null)).isEqualTo(blank.copy(clearTime = true))
        assertThat(effectiveTime(timed, planWithTime(blank, timed, null))).isNull()
        // Un hábito sin hora no necesita quitar nada.
        assertThat(planWithTime(blank.copy(startTime = nine), habit().habit, null)).isEqualTo(blank)
    }

    @Test
    fun `elegir otra hora la guarda y la del habito vuelve a sin cambio`() {
        val blank = DayPlan("h1", today)
        val timed = habit().at(seven).habit
        val moved = planWithTime(blank.copy(clearTime = true), timed, nine)
        assertThat(moved).isEqualTo(blank.copy(startTime = nine))
        assertThat(isTimeChanged(timed, moved)).isTrue()
        val back = planWithTime(moved, timed, seven)
        assertThat(back).isEqualTo(blank)
        assertThat(isTimeChanged(timed, back)).isFalse()
    }

    @Test
    fun `los minutos del habito vuelven a sin cambio`() {
        val h = habit(minutes = 45).habit
        val blank = DayPlan("h1", today)
        assertThat(planWithMinutes(blank, h, 30).minutes).isEqualTo(30)
        assertThat(isMinutesChanged(h, planWithMinutes(blank, h, 30))).isTrue()
        assertThat(planWithMinutes(blank.copy(minutes = 30), h, 45).minutes).isNull()
        assertThat(isMinutesChanged(h, null)).isFalse()
    }

    @Test
    fun `el ajuste del dia junta hora, minutos, limites y quitado`() {
        val h = habit(minutes = 10).at(seven).habit
        assertThat(daySetting(h, null)).isEqualTo(DaySetting(seven, false, 10, false, listOf(5, 10, 15, 20), false))
        val s = daySetting(h, DayPlan("h1", today, startTime = nine, minutes = 20, skipped = true))
        assertThat(s).isEqualTo(DaySetting(nine, true, 20, true, listOf(5, 10, 15, 20), true))
    }

    // ---- Avisos del día ----

    @Test
    fun `cuenta los avisos con hora, que tocan, sin quitar y sin registrar`() {
        val timed = habit("a").at(seven)
        val untimed = habit("b")
        val timedToday = habit("c")
        val skipped = habit("d").at(nine)
        val logged = habit("e").at(nine)
        val notDue = habit("f", days = setOf(DayOfWeek.MONDAY)).at(seven)
        val items = listOf(timed, untimed, timedToday, skipped, logged, notDue)
        val plans = listOf(
            DayPlan("c", today, startTime = nine),
            DayPlan("d", today, skipped = true),
            // El plan de otro día no cuenta.
            DayPlan("b", tomorrow, startTime = nine),
        )
        assertThat(habitAlarmCount(items, plans, listOf(logOf(logged, today)), today, alarmsEnabled = true)).isEqualTo(2)
    }

    @Test
    fun `sin hora quitada no suena y con avisos apagados no suena nada`() {
        val items = listOf(habit("a").at(seven))
        assertThat(habitAlarmCount(items, listOf(DayPlan("a", today, clearTime = true)), emptyList(), today, true)).isEqualTo(0)
        assertThat(habitAlarmCount(items, emptyList(), emptyList(), today, alarmsEnabled = false)).isEqualTo(0)
        assertThat(habitAlarmCount(items, emptyList(), emptyList(), today, alarmsEnabled = true)).isEqualTo(1)
    }

    @Test
    fun `un semanal con hora ese dia tambien suena`() {
        val weekly = habit("w", timesPerWeek = 3)
        assertThat(habitAlarmCount(listOf(weekly), emptyList(), emptyList(), today, true)).isEqualTo(0)
        assertThat(habitAlarmCount(listOf(weekly), listOf(DayPlan("w", today, startTime = nine)), emptyList(), today, true)).isEqualTo(1)
    }

    // ---- Planifica mañana ----

    @Test
    fun `planifica manana sale desde la hora de la noche si manana tiene habitos sin plan`() {
        val items = listOf(habit("a"))
        assertThat(offersPlanTomorrow(LocalTime(20, 59), evening, tomorrow, items, emptySet())).isFalse()
        assertThat(offersPlanTomorrow(evening, evening, tomorrow, items, emptySet())).isTrue()
        assertThat(offersPlanTomorrow(LocalTime(23, 30), evening, tomorrow, items, setOf(tomorrow))).isFalse()
        // Mañana (jueves) sin hábitos: no hay nada que planificar.
        val mondays = listOf(habit("m", days = setOf(DayOfWeek.MONDAY)))
        assertThat(offersPlanTomorrow(LocalTime(23, 30), evening, tomorrow, mondays, emptySet())).isFalse()
    }
}
