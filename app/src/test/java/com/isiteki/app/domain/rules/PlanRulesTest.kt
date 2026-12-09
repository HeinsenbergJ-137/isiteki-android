package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Test

// D-028: hora del hábito y plan de un día. Hoy = miércoles 2026-12-09.
class PlanRulesTest {

    private val today = dec(9)
    private val seven = LocalTime(7, 0)
    private val nine = LocalTime(9, 0)

    private fun HabitWithSchedules.at(time: LocalTime?, order: Int = 0) =
        copy(habit = habit.copy(startTime = time, sortOrder = order))

    private fun plan(id: String = "h1", date: LocalDate = today, time: LocalTime? = null, clear: Boolean = false, minutes: Int? = null) =
        DayPlan(habitId = id, localDate = date, startTime = time, clearTime = clear, minutes = minutes)

    // ---- Hora y minutos efectivos ----

    @Test
    fun `hora efectiva por defecto, del dia y sin hora`() {
        val h = habit().at(seven).habit
        assertThat(effectiveTime(h, null)).isEqualTo(seven)
        assertThat(effectiveTime(h, plan(minutes = 20))).isEqualTo(seven)
        assertThat(effectiveTime(h, plan(time = nine))).isEqualTo(nine)
        assertThat(effectiveTime(h, plan(clear = true))).isNull()
        // Quitar la hora manda aunque el plan traiga una.
        assertThat(effectiveTime(h, plan(time = nine, clear = true))).isNull()
        // Un hábito sin hora puede tenerla solo ese día.
        assertThat(effectiveTime(habit().habit, plan(time = nine))).isEqualTo(nine)
        assertThat(effectiveTime(habit().habit, null)).isNull()
    }

    @Test
    fun `minutos efectivos del plan o del habito`() {
        val h = habit(minutes = 45).habit
        assertThat(effectiveMinutes(h, null)).isEqualTo(45)
        assertThat(effectiveMinutes(h, plan(time = nine))).isEqualTo(45)
        assertThat(effectiveMinutes(h, plan(minutes = 90))).isEqualTo(90)
    }

    @Test
    fun `los minutos del plan se ajustan al maximo vigente si el habito baja despues`() {
        // Codex F1: plan de 240 con un hábito de 120; después el hábito baja a 10 (máximo 20).
        val before = habit(minutes = 120).habit
        assertThat(effectiveMinutes(before, plan(minutes = 240))).isEqualTo(240)
        val after = before.copy(minutes = 10)
        assertThat(effectiveMinutes(after, plan(minutes = 240))).isEqualTo(20)
        assertThat(daySetting(after, plan(minutes = 240)).minutes).isEqualTo(20)
        assertThat(clampDayMinutes(after, 3)).isEqualTo(5)
        assertThat(clampDayMinutes(habit(minutes = 45).habit, 90)).isEqualTo(90)
    }

    // ---- Límite de minutos de un día ----

    @Test
    fun `los minutos de un dia van de 5 al doble del habito en pasos de 5`() {
        val h = habit(minutes = 45).habit
        assertThat(dayMinutesRange(h).first).isEqualTo(5)
        assertThat(dayMinutesRange(h).last).isEqualTo(90)
        assertThat(isValidDayMinutes(h, 90)).isTrue()
        assertThat(isValidDayMinutes(h, 5)).isTrue()
        assertThat(isValidDayMinutes(h, 95)).isFalse()
        assertThat(isValidDayMinutes(h, 0)).isFalse()
        assertThat(isValidDayMinutes(h, 32)).isFalse()
        // Un hábito de 10 min no se convierte en 4 h.
        assertThat(dayMinutesRange(habit(minutes = 10).habit).toList()).containsExactly(5, 10, 15, 20).inOrder()
        assertThat(dayMinutesRange(habit(minutes = 5).habit).toList()).containsExactly(5, 10).inOrder()
    }

    @Test
    fun `los minutos de un dia nunca pasan de 240`() {
        val h = habit(minutes = 180).habit
        assertThat(dayMinutesRange(h).last).isEqualTo(240)
        assertThat(isValidDayMinutes(h, 240)).isTrue()
        assertThat(isValidDayMinutes(h, 245)).isFalse()
        assertThat(isValidDayMinutes(h, 360)).isFalse()
    }

    // ---- Qué días se planifican ----

    @Test
    fun `solo se planifica hoy y manana, nunca el pasado`() {
        val h = habit()
        assertThat(checkPlan(h, plan(), today)).isEqualTo(PlanCheck.OK)
        assertThat(checkPlan(h, plan(date = dec(10)), today)).isEqualTo(PlanCheck.OK)
        assertThat(checkPlan(h, plan(date = dec(8)), today)).isEqualTo(PlanCheck.PAST)
        assertThat(checkPlan(h, plan(date = dec(1)), today)).isEqualTo(PlanCheck.PAST)
        assertThat(checkPlan(h, plan(date = dec(11)), today)).isEqualTo(PlanCheck.TOO_FAR)
        assertThat(isPlannableDate(dec(8), today)).isFalse()
    }

    @Test
    fun `manana se planifica aunque cruce de mes y de ano`() {
        val h = habit()
        assertThat(checkPlan(h, plan(date = LocalDate(2027, 1, 1)), LocalDate(2026, 12, 31))).isEqualTo(PlanCheck.OK)
    }

    @Test
    fun `no se planifica un dia en que el habito no toca`() {
        // Solo lunes: el miércoles no toca, el lunes siguiente queda lejos.
        val mondays = habit(days = setOf(DayOfWeek.MONDAY))
        assertThat(checkPlan(mondays, plan(), today)).isEqualTo(PlanCheck.NOT_DUE)
        // Archivado desde mañana: hoy sí, mañana no.
        val archived = habit(archivedOn = dec(10))
        assertThat(checkPlan(archived, plan(), today)).isEqualTo(PlanCheck.OK)
        assertThat(checkPlan(archived, plan(date = dec(10)), today)).isEqualTo(PlanCheck.NOT_DUE)
        // Dado de alta mañana: hoy aún no existe.
        assertThat(checkPlan(habit(createdOn = dec(10)), plan(), today)).isEqualTo(PlanCheck.NOT_DUE)
    }

    @Test
    fun `un semanal activo se planifica cualquier dia de su semana`() {
        val weekly = habit(timesPerWeek = 2)
        assertThat(isDueOn(weekly, today)).isTrue()
        assertThat(checkPlan(weekly, plan(time = nine), today)).isEqualTo(PlanCheck.OK)
    }

    @Test
    fun `minutos fuera del limite se rechazan`() {
        val h = habit(minutes = 30)
        assertThat(checkPlan(h, plan(minutes = 60), today)).isEqualTo(PlanCheck.OK)
        assertThat(checkPlan(h, plan(minutes = 65), today)).isEqualTo(PlanCheck.MINUTES_OUT_OF_RANGE)
        assertThat(checkPlan(h, plan(minutes = 12), today)).isEqualTo(PlanCheck.MINUTES_OUT_OF_RANGE)
    }

    // ---- Quitar de hoy ----

    @Test
    fun `quitar no cambia el porcentaje de semana ni la racha`() {
        // Las reglas de semana y racha no leen planes: un quitado sigue exigido.
        val a = habit("a")
        val b = habit("b")
        val logs = listOf(logOf(a, dec(8)), logOf(a, today))
        val week = weekCompletion(listOf(a, b), logs, dec(7))
        assertThat(week.expected).isEqualTo(14)
        assertThat(week.done).isEqualTo(2)
        assertThat(dayCompletion(listOf(a, b), logs, today).isFull).isFalse()
        val streak = computeStreak(logs.map { it.localDate }, today, isOpenDay = { it >= dec(8) })
        assertThat(streak.current).isEqualTo(2)
    }

    @Test
    fun `registrar un quitado lo devuelve a hoy`() {
        val skipped = plan(minutes = 20).copy(skipped = true)
        assertThat(planAfterLog(skipped)).isEqualTo(skipped.copy(skipped = false))
        // Conserva lo demás del plan (los minutos del día).
        assertThat(planAfterLog(skipped)?.minutes).isEqualTo(20)
        assertThat(planAfterLog(plan(minutes = 20))).isNull()
        assertThat(planAfterLog(null)).isNull()
    }

    // ---- Orden de agenda ----

    @Test
    fun `primero los que tienen hora, por hora, y despues los demas por orden del usuario`() {
        val noTimeFirst = habit("a").at(null, order = 0)
        val atNine = habit("b").at(nine, order = 1)
        val atSeven = habit("c").at(seven, order = 2)
        val noTimeLast = habit("d").at(null, order = 3)
        val order = agendaOrder(listOf(noTimeLast, atNine, noTimeFirst, atSeven), emptyList(), today)
        assertThat(order.map { it.habit.id }).containsExactly("c", "b", "a", "d").inOrder()
    }

    @Test
    fun `empate de hora por orden del usuario`() {
        val second = habit("x").at(seven, order = 5)
        val first = habit("y").at(seven, order = 1)
        assertThat(agendaOrder(listOf(second, first), emptyList(), today).map { it.habit.id }).containsExactly("y", "x").inOrder()
    }

    @Test
    fun `la agenda usa la hora del dia y solo los planes de ese dia`() {
        val a = habit("a").at(seven, order = 0)
        val b = habit("b").at(null, order = 1)
        val plans = listOf(plan("b", time = LocalTime(6, 0)), plan("a", clear = true), plan("a", date = dec(10), time = LocalTime(5, 0)))
        assertThat(agendaOrder(listOf(a, b), plans, today).map { it.habit.id }).containsExactly("b", "a").inOrder()
        assertThat(agendaOrder(listOf(a, b), plans, dec(10)).map { it.habit.id }).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `los cumplidos no se mueven en la agenda`() {
        // El orden no recibe registros: marcar uno no lo baja ni lo sube.
        val items = listOf(habit("a").at(seven), habit("b").at(nine))
        assertThat(agendaOrder(items, emptyList(), today)).isEqualTo(agendaOrder(items.reversed(), emptyList(), today))
    }

    // ---- Planificar el día ----

    @Test
    fun `pide plan si el dia tiene habitos y no esta planificado`() {
        val due = dueOn(listOf(habit("a"), habit("m", days = setOf(DayOfWeek.MONDAY))), today)
        assertThat(due.map { it.habit.id }).containsExactly("a")
        assertThat(needsPlan(today, due, emptySet())).isTrue()
        assertThat(needsPlan(today, due, setOf(today))).isFalse()
        assertThat(needsPlan(today, due, setOf(dec(10)))).isTrue()
        assertThat(needsPlan(today, emptyList(), emptySet())).isFalse()
    }

    @Test
    fun `los dias planificados olvidan el pasado y guardan como mucho 2`() {
        assertThat(plannedDatesAfter(emptySet(), today, today)).containsExactly(today)
        assertThat(plannedDatesAfter(setOf(today), dec(10), today)).containsExactly(today, dec(10))
        assertThat(plannedDatesAfter(setOf(dec(7), dec(8)), today, today)).containsExactly(today)
        // Al día siguiente, el plan de ayer se olvida.
        assertThat(plannedDatesAfter(setOf(today, dec(10)), dec(11), dec(10))).containsExactly(dec(10), dec(11))
    }

    @Test
    fun `al retroceder el reloj el dia confirmado se conserva y se olvida lo de mas alla de manana`() {
        // Codex F8: 10 y 11 planificados; el reloj vuelve al 9 y se confirma el 9.
        val after = plannedDatesAfter(setOf(dec(10), dec(11)), today, today)
        assertThat(after).containsExactly(today, dec(10))
        assertThat(needsPlan(today, listOf(habit("a")), after)).isFalse()
    }
}
