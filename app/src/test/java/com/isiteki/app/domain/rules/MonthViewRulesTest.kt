package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.PendingHabitChange
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Test

// Hojas, columnas y VIDA de Mes (D-031). Hoy = miércoles 2026-12-09.
class MonthViewRulesTest {

    private val today = dec(9)
    private val december = YearMonth(2026, 12)

    @Test
    fun `la cuenta del dia cuenta todo lo que tocaba y solo lo hecho como hecho`() {
        val cells = listOf(
            MonthCell.DONE,
            MonthCell.NOT_DUE,
            MonthCell.PENDING,
            MonthCell.AVAILABLE,
            MonthCell.SKIPPED,
            MonthCell.DONE,
        )
        assertThat(dayTally(cells)).isEqualTo(DayTally(done = 2, due = 5))
        assertThat(dayTally(emptyList())).isEqualTo(DayTally(0, 0))
    }

    @Test
    fun `veces y minutos del mes con los minutos congelados y sin registros futuros`() {
        val h = habit(minutes = 30)
        val logs = listOf(
            logOf(h, LocalDate(2026, 11, 30)), // otro mes
            logOf(h, dec(1)),
            logOf(h, dec(2)).copy(minutes = 45), // congelado con otro valor
            logOf(h, dec(10)), // futuro (D-011)
            logOf(habit(id = "otro"), dec(3)),
        )
        assertThat(monthHabitTotals("h1", december, logs, today)).isEqualTo(MonthHabitTotals(times = 2, minutes = 75))
    }

    @Test
    fun `la columna se rotula con la cadencia del ultimo dia activo hasta hoy`() {
        val weekly = habit(timesPerWeek = 2)
        assertThat(monthColumnCadence(weekly, december, today)).isEqualTo(Cadence.TimesPerWeek(2))

        // Semanal hasta el 7, días fijos desde el 7: hoy manda la versión nueva.
        val changed = weekly.copy(schedules = weekly.schedules + HabitSchedule("h1", dec(7), Cadence.Days(setOf(today.dayOfWeek))))
        assertThat(monthColumnCadence(changed, december, today)).isInstanceOf(Cadence.Days::class.java)

        // Alta futura: la del primer día en que existe.
        assertThat(monthColumnCadence(habit(createdOn = dec(20), timesPerWeek = 3), december, today))
            .isEqualTo(Cadence.TimesPerWeek(3))
        // Archivado antes del mes: no hay cadencia.
        assertThat(monthColumnCadence(habit(archivedOn = LocalDate(2026, 11, 30)), december, today)).isNull()
    }

    @Test
    fun `cambios que aun no valen`() {
        val jan1 = LocalDate(2027, 1, 1)
        val base = habit().habit
        assertThat(upcomingChange(base, today)).isNull()
        assertThat(upcomingChange(base.copy(createdOn = jan1), today)).isEqualTo(UpcomingChange(UpcomingKind.STARTS, jan1))
        val pending = PendingHabitChange(jan1, area = Area.MIND, type = HabitType.ASPIRATIONAL, minutes = 15)
        assertThat(upcomingChange(base.copy(pending = pending), today)).isEqualTo(UpcomingChange(UpcomingKind.CHANGES, jan1))
        assertThat(upcomingChange(base.copy(pending = pending.copy(from = today)), today)).isNull() // ya vale
        assertThat(upcomingChange(base.copy(archivedOn = jan1, pending = pending), today))
            .isEqualTo(UpcomingChange(UpcomingKind.ENDS, jan1))
        assertThat(upcomingChange(base.copy(archivedOn = today), today)).isNull() // ya archivado
    }

    @Test
    fun `vida en semanas con nacimiento, sin nacimiento y pasado el horizonte`() {
        assertThat(lifeWeeks(null, today, 80)).isNull()
        assertThat(lifeWeeks(dec(10), today, 80)).isNull() // nacimiento posterior a hoy

        val life = LifeWeeks(current = 1407, total = 4160)
        assertThat(life.lived).isEqualTo(1406)
        assertThat(life.left).isEqualTo(2753)
        assertThat(life.percentTenths).isEqualTo(338)
        assertThat(life.currentInGrid).isTrue()

        val newborn = lifeWeeks(dec(7), today, 80)!!
        assertThat(newborn).isEqualTo(LifeWeeks(1, 4160))
        assertThat(newborn.lived).isEqualTo(0)

        val beyond = LifeWeeks(current = 5300, total = 5200)
        assertThat(beyond.lived).isEqualTo(5200)
        assertThat(beyond.left).isEqualTo(0)
        assertThat(beyond.percentTenths).isEqualTo(1000)
        assertThat(beyond.currentInGrid).isFalse()
    }
}
