package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthGoal
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.WEEKDAYS
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import com.isiteki.app.testing.reschedule
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Test

/** Lecturas de Mes de un vistazo (D-040). Calendario: 2026-12-07 es lunes; el 1 de diciembre, martes. */
class MonthSummaryRulesTest {

    private val dec2026 = YearMonth(2026, 12)

    private fun facts(
        habits: List<HabitWithSchedules>,
        logs: List<HabitLog> = emptyList(),
        today: LocalDate = dec(10),
        start: LocalDate = NOV30,
        reviews: List<MorningReview> = emptyList(),
    ) = MonthFacts(habits, logs, emptyList(), reviews, today, start)

    // ---- dayHeat ----

    @Test
    fun `calor del dia - completo, a medias, vacio, futuro, antes de la app y neutro`() {
        val a = habit("a")
        val b = habit("b", days = WEEKDAYS)
        val f = facts(listOf(a, b), listOf(logOf(a, dec(1)), logOf(b, dec(1)), logOf(a, dec(2))), start = dec(1))
        assertThat(dayHeat(dec(1), f).kind).isEqualTo(DayHeatKind.FULL)
        with(dayHeat(dec(2), f)) {
            assertThat(kind).isEqualTo(DayHeatKind.PARTIAL)
            assertThat(fraction).isEqualTo(0.5f)
            assertThat(done to due).isEqualTo(1 to 2)
        }
        assertThat(dayHeat(dec(3), f).kind).isEqualTo(DayHeatKind.EMPTY)
        assertThat(dayHeat(dec(11), f).kind).isEqualTo(DayHeatKind.FUTURE)
        assertThat(dayHeat(NOV30, f).kind).isEqualTo(DayHeatKind.BEFORE_APP)
        // Hoy sin nada: vacío (pendiente, nunca fallado); el contorno lo pone la UI.
        assertThat(dayHeat(dec(10), f).kind).isEqualTo(DayHeatKind.EMPTY)
    }

    @Test
    fun `dia neutro - sin dias fijos y sin registros, y uno solo con un semanal hecho cuenta como completo`() {
        val weekdays = habit("w", days = WEEKDAYS)
        val weekly = habit("x", timesPerWeek = 2)
        val f = facts(listOf(weekdays, weekly), listOf(logOf(weekly, dec(6))))
        assertThat(dayHeat(dec(5), f).kind).isEqualTo(DayHeatKind.NEUTRAL) // sábado
        assertThat(dayHeat(dec(6), f).kind).isEqualTo(DayHeatKind.FULL) // domingo con el semanal
    }

    // ---- fixedTally y resumen del mes ----

    @Test
    fun `dias fijos - un dia abierto sin marcar no cuenta, uno cerrado si y lo marcado abierto tambien`() {
        val a = habit("a", createdOn = dec(1))
        val f = facts(listOf(a), listOf(logOf(a, dec(1)), logOf(a, dec(9))))
        val tally = fixedTally(dec2026.days, f)
        // Cerrados del 1 al 8 (8), más el 9 abierto y marcado: 2 de 9. El 10 (hoy, sin marcar) no cuenta.
        assertThat(tally).isEqualTo(FixedTally(done = 2, due = 9))
        assertThat(tally.percent).isEqualTo(22)
    }

    @Test
    fun `primer mes de uso - lo anterior al primer dia no cuenta`() {
        val a = habit("a")
        val f = facts(listOf(a), listOf(logOf(a, dec(5))), start = dec(5))
        assertThat(fixedTally(dec2026.days, f)).isEqualTo(FixedTally(done = 1, due = 4)) // del 5 al 8; el 9, abierto y sin marcar, no
    }

    @Test
    fun `mes vacio - sin habitos todo es neutro o futuro y las cifras salen vacias`() {
        val f = facts(emptyList())
        assertThat(monthHeat(dec2026, f).map { it.kind }.toSet()).containsExactly(DayHeatKind.NEUTRAL, DayHeatKind.FUTURE)
        assertThat(monthQuickSummary(dec2026, f, null)).isEqualTo(MonthQuickSummary(null, 0, 0, 0))
        assertThat(closestLevelUp(f)).isNull()
        assertThat(monthAreaMinutes(dec2026, f).map { it.second }).containsExactly(0L, 0L, 0L, 0L)
    }

    @Test
    fun `resumen del mes - objetivos logrados de los escritos y minutos ganados, sin los futuros`() {
        val a = habit("a", minutes = 45)
        val plan = MonthPlan(dec2026, goals = listOf(MonthGoal(0, "Uno", done = true), MonthGoal(1, "Dos"), MonthGoal(2, "Tres")))
        val f = facts(listOf(a), listOf(logOf(a, dec(9)), logOf(a, dec(12))))
        val summary = monthQuickSummary(dec2026, f, plan)
        assertThat(summary.minutes).isEqualTo(45)
        assertThat(summary.goalsDone to summary.goalsTotal).isEqualTo(1 to 3)
    }

    // ---- Semanas del mes ----

    @Test
    fun `semanas del mes - van al mes de su lunes, tambien la que cruza de mes`() {
        val a = habit("a")
        val f = facts(listOf(a), (1..9).map { logOf(a, dec(it)) })
        val weeks = monthWeeks(dec2026, f)
        assertThat(weeks.map { it.monday }).containsExactly(dec(7), dec(14), dec(21), dec(28)).inOrder()
        assertThat(weeks.map { it.number }).containsExactly(1, 2, 3, 4).inOrder()
        assertThat(weeks.first().state).isEqualTo(WeekState.CURRENT)
        assertThat(weeks[1].state).isEqualTo(WeekState.FUTURE)
        // La del 30 de noviembre (cruza a diciembre) es de noviembre: S5.
        val november = monthWeeks(YearMonth(2026, 11), f)
        assertThat(november.last().monday).isEqualTo(NOV30)
        assertThat(november.last().number).isEqualTo(5)
        // 6 de 7 días (falta el lunes 30): 85 %, contada.
        assertThat(november.last().state).isEqualTo(WeekState.COUNTED)
        assertThat(november.last().percent).isEqualTo(85)
    }

    // ---- Horas por área y nivel más cercano ----

    @Test
    fun `horas por area - de mas a menos y el area mas cercana a subir con su rango`() {
        val career = habit("c", area = Area.CAREER, minutes = 240)
        val body = habit("b", area = Area.BODY, minutes = 30)
        val logs = (1..6).map { logOf(career, dec(it)) } + HabitLog("c", dec(7), 180, Area.CAREER) +
            listOf(logOf(body, dec(1)))
        val f = facts(listOf(career, body), logs)
        assertThat(monthAreaMinutes(dec2026, f).first()).isEqualTo(Area.CAREER to 1620L)
        // Profesión 27 h: nivel 3, faltan 3 h para el 4 (rango D). Cuerpo 0,5 h: faltan 4,5 h para el 2.
        val closest = closestLevelUp(f)!!
        assertThat(closestLevelUpText(closest)).isEqualTo("Profesión: faltan 3 h para NV 4 · D")
    }

    @Test
    fun `nivel mas cercano - un area en DOMINIO no cuenta`() {
        val mind = HabitLog("m", dec(1), MASTERY_MINUTES.toInt(), Area.MIND)
        val body = HabitLog("b", dec(1), 290, Area.BODY)
        val closest = closestLevelUp(facts(emptyList(), listOf(mind, body)))!!
        assertThat(closest.area).isEqualTo(Area.BODY)
        assertThat(closestLevelUpText(closest)).isEqualTo("Cuerpo: faltan 0,2 h para NV 2 · E")
    }

    // ---- Resumen de la semana ----

    @Test
    fun `resumen de la semana - racha y escudo usado en su semana`() {
        val a = habit("a")
        val logs = listOf(1, 2, 3, 5, 6, 7, 8).map { logOf(a, dec(it)) }
        val f = facts(listOf(a), logs, today = dec(8))
        val previous = weekQuickSummary(NOV30, f)
        assertThat(previous.shieldFree).isFalse() // el jueves 4 lo salvó el escudo
        val current = weekQuickSummary(dec(7), f)
        assertThat(current.shieldFree).isTrue()
        assertThat(current.streak).isEqualTo(7)
        assertThat(current.minutes).isEqualTo(60)
        assertThat(current.percent).isEqualTo(28)
    }

    // ---- Tarjetas de hábito ----

    @Test
    fun `tarjeta - tira con antes de la app, hecho, no toca, pendiente y futuro`() {
        val a = habit("a", days = WEEKDAYS)
        val f = facts(listOf(a), listOf(logOf(a, dec(3))), start = dec(2))
        val card = habitMonthCard(a, dec2026, f, leadId = null)
        assertThat(card.strip[0]).isEqualTo(StripCell.BEFORE_APP)
        assertThat(card.strip[2]).isEqualTo(StripCell.DONE)
        assertThat(card.strip[4]).isEqualTo(StripCell.NOT_DUE) // sábado 5
        assertThat(card.strip[9]).isEqualTo(StripCell.OPEN) // hoy
        assertThat(card.strip[10]).isEqualTo(StripCell.FUTURE)
        assertThat(card.strip).hasSize(31)
        // Días fijos cerrados desde el 2 (L a V: 2, 3, 4, 7, 8); el 9, abierto sin marcar, no cuenta: 1 de 5.
        assertThat(card.done to card.due).isEqualTo(1 to 5)
        assertThat(card.weekly).isNull()
    }

    @Test
    fun `tarjeta - un semanal muestra la semana con su objetivo exigible`() {
        val w = habit("w", timesPerWeek = 2)
        val card = habitMonthCard(w, dec2026, facts(listOf(w), listOf(logOf(w, dec(8)))), leadId = null)
        assertThat(card.weekly).isEqualTo(WeeklyProgress(done = 1, target = 2))
        assertThat(card.due).isEqualTo(0)
    }

    @Test
    fun `tarjeta - protagonista archivado a mitad de mes deja de serlo y conserva lo hecho`() {
        val lead = habit("a", archivedOn = dec(5))
        val other = habit("b", type = HabitType.ASPIRATIONAL)
        val plans = listOf(MonthPlan(dec2026, leadHabitId = "a"))
        val f = facts(listOf(lead, other), listOf(logOf(lead, dec(2))))
        val card = habitMonthCard(lead, dec2026, f, leadHabitOn(plans, f.habits, f.today))
        assertThat(card.lead).isFalse()
        assertThat(card.done).isEqualTo(1)
        val active = facts(listOf(habit("a"), other))
        assertThat(habitMonthCard(active.habits.first(), dec2026, active, leadHabitOn(plans, active.habits, active.today)).lead).isTrue()
    }

    @Test
    fun `resumen y tarjeta cuentan igual un registro en un dia que dejo de tocar tras editar los dias`() {
        // Alta el viernes 4, marcado ese día y, el mismo día, pasa a «solo lunes».
        val h = habit("a", createdOn = dec(4)).let { it.copy(schedules = reschedule(it.schedules, "a", setOf(DayOfWeek.MONDAY), dec(4))) }
        val f = facts(listOf(h), listOf(logOf(h, dec(4))), start = dec(4))
        val card = habitMonthCard(h, dec2026, f, leadId = null)
        assertThat(fixedTally(dec2026.days, f)).isEqualTo(FixedTally(card.done, card.due))
        assertThat(fixedTally(dec2026.days, f)).isEqualTo(FixedTally(done = 1, due = 2)) // el viernes 4 hecho, el lunes 7 no
    }
}
