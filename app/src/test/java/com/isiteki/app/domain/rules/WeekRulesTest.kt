package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.WEEKDAYS
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.junit.Test

class WeekRulesTest {

    // Semana del lunes 2026-11-30 al domingo 2026-12-06.
    private val week = (0 until 7).map { if (it == 0) NOV30 else dec(it) }

    @Test
    fun `porcentaje de semana con dias fijos y veces por semana`() {
        val daily = habit("d", days = WEEKDAYS) // 5 esperados
        val weekly = habit("w", timesPerWeek = 3) // 3 esperados
        val logs = week.take(4).map { logOf(daily, it) } + // 4 de 5
            listOf(logOf(weekly, dec(5)), logOf(weekly, dec(6))) // 2 de 3

        val c = weekCompletion(listOf(daily, weekly), logs, NOV30)
        assertThat(c.expected).isEqualTo(8)
        assertThat(c.done).isEqualTo(6)
        assertThat(c.percent).isEqualTo(75)
        assertThat(c.counts).isTrue()
    }

    @Test
    fun `un semanal hecho mas veces de las pedidas no pasa de su objetivo`() {
        val weekly = habit("w", timesPerWeek = 2)
        val logs = week.take(5).map { logOf(weekly, it) }
        assertThat(weekCompletion(listOf(weekly), logs, NOV30).done).isEqualTo(2)
        assertThat(weeklyProgress(weekly, logs, dec(3))).isEqualTo(WeeklyProgress(done = 5, target = 2))
    }

    @Test
    fun `el progreso visible nunca pasa del objetivo`() {
        assertThat(WeeklyProgress(done = 1, target = 2).label).isEqualTo("1/2")
        assertThat(WeeklyProgress(done = 2, target = 2).label).isEqualTo("2/2 ✓")
        assertThat(WeeklyProgress(done = 3, target = 2).label).isEqualTo("2/2 ✓")
    }

    @Test
    fun `las marcas de dias fijos de antes de pasar a semanal no adelantan el objetivo`() {
        // Diario lunes y martes, y desde el miércoles 2 veces por semana.
        val base = habit("h")
        val h = base.copy(schedules = reschedule(base.schedules, "h", Cadence.TimesPerWeek(2), from = dec(2)))
        val logs = listOf(logOf(h, NOV30), logOf(h, dec(1)))
        assertThat(weeklyProgress(h, logs, dec(2))).isEqualTo(WeeklyProgress(done = 0, target = 2))
        // Y cuadra con el % de la semana: 2 fijos hechos de 2, 0 semanales de 2.
        assertThat(weekCompletion(listOf(h), logs, NOV30)).isEqualTo(WeekCompletion(done = 2, expected = 4, anyLog = true))
    }

    // ---- Semana parcial (D-020): objetivo exigible = ceil(N × d / 7) ----

    @Test
    fun `semana parcial - 2 por semana creado el sabado exige 1`() {
        val h = habit("h", createdOn = dec(5), timesPerWeek = 2)
        assertThat(weeklyTarget(h, NOV30)).isEqualTo(WeeklyTarget(times = 2, activeDays = 2, required = 1))
        assertThat(weeklyProgress(h, emptyList(), dec(6))).isEqualTo(WeeklyProgress(done = 0, target = 1, isPartial = true))
        assertThat(weekCompletion(listOf(h), emptyList(), NOV30).expected).isEqualTo(1)
    }

    @Test
    fun `semana parcial - 6 por semana creado el jueves exige 4`() {
        val h = habit("h", createdOn = dec(3), timesPerWeek = 6)
        assertThat(weeklyTarget(h, NOV30)?.required).isEqualTo(4)
        assertThat(weeklyProgress(h, emptyList(), dec(3))?.label).isEqualTo("0/4")
    }

    @Test
    fun `semana parcial - 6 por semana archivado el martes con 1 marca el lunes cumple 1 de 1`() {
        val h = habit("h", archivedOn = dec(1), timesPerWeek = 6)
        val logs = listOf(logOf(h, NOV30))
        assertThat(weeklyTarget(h, NOV30)).isEqualTo(WeeklyTarget(times = 6, activeDays = 1, required = 1))
        val c = weekCompletion(listOf(h), logs, NOV30)
        assertThat(c).isEqualTo(WeekCompletion(done = 1, expected = 1, anyLog = true))
        assertThat(c.counts).isTrue()
        assertThat(weeklyProgress(h, logs, NOV30)?.label).isEqualTo("1/1 ✓")
    }

    @Test
    fun `semana parcial - 3 por semana creado el miercoles exige 3`() {
        val h = habit("h", createdOn = dec(2), timesPerWeek = 3)
        assertThat(weeklyTarget(h, NOV30)).isEqualTo(WeeklyTarget(times = 3, activeDays = 5, required = 3))
        assertThat(weeklyTarget(h, NOV30)!!.isPartial).isFalse()
        assertThat(weeklyProgress(h, emptyList(), dec(2))?.isPartial).isFalse()
    }

    @Test
    fun `semana parcial - de dias fijos a 2 por semana el viernes exige 1`() {
        val base = habit("h")
        val h = base.copy(schedules = reschedule(base.schedules, "h", Cadence.TimesPerWeek(2), from = dec(4)))
        assertThat(weeklyTarget(h, NOV30)).isEqualTo(WeeklyTarget(times = 2, activeDays = 3, required = 1))
        // Lunes a jueves en días fijos (4 esperados) + 1 semanal exigible.
        assertThat(weekCompletion(listOf(h), emptyList(), NOV30).expected).isEqualTo(5)
    }

    @Test
    fun `semana parcial - la semana entera exige N y sin dias activos no cuenta`() {
        assertThat(weeklyTarget(habit("h", timesPerWeek = 6), NOV30)?.required).isEqualTo(6)
        assertThat(weeklyTarget(habit("h", createdOn = dec(7), timesPerWeek = 6), NOV30)).isNull()
        assertThat(weekCompletion(listOf(habit("h", createdOn = dec(7), timesPerWeek = 6)), emptyList(), NOV30).expected).isEqualTo(0)
    }

    @Test
    fun `semana parcial - las marcas de mas suman minutos pero no suben el porcentaje`() {
        val h = habit("h", createdOn = dec(5), timesPerWeek = 2) // exige 1
        val logs = listOf(logOf(h, dec(5)), logOf(h, dec(6)))
        assertThat(weekCompletion(listOf(h), logs, NOV30)).isEqualTo(WeekCompletion(done = 1, expected = 1, anyLog = true))
        assertThat(weeklyProgress(h, logs, dec(6))?.label).isEqualTo("1/1 ✓")
        assertThat(totalMinutes(logs)).isEqualTo(60)
    }

    @Test
    fun `objetivo exigible para todos los N y d`() {
        for (n in 1..6) {
            assertThat(requiredTimes(n, 7)).isEqualTo(n)
            assertThat(requiredTimes(n, 0)).isEqualTo(0)
            for (d in 1..7) assertThat(requiredTimes(n, d)).isEqualTo(Math.ceil(n * d / 7.0).toInt())
        }
    }

    @Test
    fun `semana justo en 69 por ciento no cuenta y en 70 si`() {
        assertThat(WeekCompletion(done = 69, expected = 100, anyLog = true).counts).isFalse()
        assertThat(WeekCompletion(done = 70, expected = 100, anyLog = true).counts).isTrue()
        // 7 de 10 es justo el 70 %.
        assertThat(WeekCompletion(done = 7, expected = 10, anyLog = true).counts).isTrue()
        // 2 de 3 es 66,6 %: no cuenta aunque se redondee.
        assertThat(WeekCompletion(done = 2, expected = 3, anyLog = true).counts).isFalse()
    }

    @Test
    fun `estados de semana`() {
        val daily = habit("d")
        val all = week.map { logOf(daily, it) }
        assertThat(weekState(listOf(daily), all, NOV30, today = dec(10), startDate = NOV30)).isEqualTo(WeekState.COUNTED)
        assertThat(weekState(listOf(daily), all.take(2), NOV30, dec(10), NOV30)).isEqualTo(WeekState.NOT_COUNTED)
        assertThat(weekState(listOf(daily), emptyList(), NOV30, dec(10), NOV30)).isEqualTo(WeekState.UNLOGGED)
        assertThat(weekState(listOf(daily), all, NOV30, today = dec(3), startDate = NOV30)).isEqualTo(WeekState.CURRENT)
        assertThat(weekState(listOf(daily), all, dec(7), today = dec(3), startDate = NOV30)).isEqualTo(WeekState.FUTURE)
        assertThat(weekState(listOf(daily), all, NOV30, today = dec(20), startDate = dec(14))).isEqualTo(WeekState.BEFORE_APP)
    }

    @Test
    fun `dia completo y el toque que lo completa`() {
        val a = habit("a")
        val b = habit("b")
        val before = dayCompletion(listOf(a, b), listOf(logOf(a, dec(2))), dec(2))
        assertThat(before).isEqualTo(DayCompletion(done = 1, scheduled = 2))
        assertThat(completesDay(before, isScheduledToday = true, wasDone = false)).isTrue()
        assertThat(completesDay(before, isScheduledToday = false, wasDone = false)).isFalse()
        assertThat(completesDay(DayCompletion(0, 2), isScheduledToday = true, wasDone = false)).isFalse()
        assertThat(completesDay(DayCompletion(0, 0), isScheduledToday = false, wasDone = false)).isFalse()
    }

    // ---- Reloj de vida ----

    @Test
    fun `80 años son 4160 semanas`() {
        assertThat(totalLifeWeeks(80)).isEqualTo(4_160)
        assertThat(lifeWeekText(1_534, 4_160)).isEqualTo("Semana 1.534 de 4.160")
    }

    @Test
    fun `semana de vida para un nacimiento en lunes`() {
        val birth = LocalDate(2000, 1, 3) // lunes
        assertThat(birth.dayOfWeek).isEqualTo(DayOfWeek.MONDAY)
        assertThat(weekOfLife(birth, birth)).isEqualTo(1)
        assertThat(weekOfLife(birth, LocalDate(2000, 1, 9))).isEqualTo(1) // domingo
        assertThat(weekOfLife(birth, LocalDate(2000, 1, 10))).isEqualTo(2) // lunes
    }

    @Test
    fun `semana de vida para un nacimiento en domingo`() {
        val birth = LocalDate(2000, 1, 2) // domingo
        assertThat(birth.dayOfWeek).isEqualTo(DayOfWeek.SUNDAY)
        assertThat(weekOfLife(birth, birth)).isEqualTo(1)
        // Al día siguiente ya es lunes: empieza la semana 2.
        assertThat(weekOfLife(birth, LocalDate(2000, 1, 3))).isEqualTo(2)
    }

    @Test
    fun `año bisiesto en el reloj del año`() {
        assertThat(yearSpentPercent(LocalDate(2028, 12, 31))).isEqualTo(100)
        assertThat(yearSpentPercent(LocalDate(2028, 2, 29))).isEqualTo(60 * 100 / 366)
        assertThat(yearSpentPercent(LocalDate(2027, 7, 2))).isEqualTo(183 * 100 / 365)
    }

    @Test
    fun `semana de vida que cruza un 29 de febrero`() {
        val birth = LocalDate(2000, 1, 3) // lunes
        // 2028-02-28 (lunes) y 2028-03-06 (lunes) están a 1 semana aunque haya 29 de febrero en medio.
        val w = weekOfLife(birth, LocalDate(2028, 2, 28))
        assertThat(weekOfLife(birth, LocalDate(2028, 3, 6))).isEqualTo(w + 1)
    }
}
