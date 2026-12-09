package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.WEEKDAYS
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import com.isiteki.app.testing.review
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import org.junit.Test

class MonthRulesTest {

    @Test
    fun `dias del mes incluidos febrero bisiesto`() {
        assertThat(daysOfMonth(2026, Month.DECEMBER)).hasSize(31)
        assertThat(daysOfMonth(2027, Month.FEBRUARY)).hasSize(28)
        assertThat(daysOfMonth(2028, Month.FEBRUARY)).hasSize(29)
        assertThat(daysOfMonth(2026, Month.DECEMBER).first()).isEqualTo(dec(1))
    }

    @Test
    fun `estados de celda en el mes`() {
        // Alta el 1/12, laborables. Hoy: miércoles 9. Revisión del 7 sin confirmar... el 8 es ayer.
        val h = habit(createdOn = dec(1), days = WEEKDAYS)
        val logs = listOf(logOf(h, dec(1)), logOf(h, dec(2)), logOf(h, dec(4)))
        val grid = buildMonthGrid(2026, Month.DECEMBER, listOf(h), logs, emptyList(), today = dec(9))
        val cells = grid.rows.single().cells

        assertThat(cells[0]).isEqualTo(CellState.DONE) // 1
        assertThat(cells[2]).isEqualTo(CellState.MISSED) // 3 jueves
        assertThat(cells[4]).isEqualTo(CellState.NOT_SCHEDULED) // 5 sábado
        assertThat(cells[7]).isEqualTo(CellState.PENDING) // 8 ayer, abierto
        assertThat(cells[8]).isEqualTo(CellState.PENDING) // 9 hoy
        assertThat(cells[9]).isEqualTo(CellState.FUTURE) // 10
        // Cerrados: 1,2,3,4,7 -> 3 cumplidos de 5 = 60 %.
        assertThat(grid.rows.single().percent).isEqualTo(60)
    }

    @Test
    fun `sin dias cerrados no hay porcentaje`() {
        val h = habit(createdOn = dec(9))
        val grid = buildMonthGrid(2026, Month.DECEMBER, listOf(h), emptyList(), emptyList(), today = dec(9))
        assertThat(grid.rows.single().percent).isNull()
        assertThat(completionPercent(listOf(CellState.DONE, CellState.MISSED, CellState.MISSED))).isEqualTo(33)
    }

    @Test
    fun `filas solo de habitos activos en el mes`() {
        val archivedBefore = habit(id = "old", createdOn = LocalDate(2026, 10, 1), archivedOn = LocalDate(2026, 11, 15))
        val archivedDuring = habit(id = "mid", createdOn = LocalDate(2026, 10, 1), archivedOn = dec(10))
        val future = habit(id = "new", createdOn = LocalDate(2027, 1, 3))
        val grid =
            buildMonthGrid(2026, Month.DECEMBER, listOf(archivedBefore, archivedDuring, future), emptyList(), emptyList(), today = dec(20))
        assertThat(grid.rows.map { it.habit.habit.id }).containsExactly("mid")
        // Desde el archivo, no programado (no fallado).
        assertThat(grid.rows.single().cells[10]).isEqualTo(CellState.NOT_SCHEDULED)
    }

    @Test
    fun `un archivo con efecto futuro aun no atenua ni reordena la fila`() {
        // Archivado con efecto el día 8 (tras un día ya cerrado), visto el día 7.
        val first = habit(id = "a", archivedOn = dec(8)).let { it.copy(habit = it.habit.copy(sortOrder = 0)) }
        val second = habit(id = "b").let { it.copy(habit = it.habit.copy(sortOrder = 1)) }
        val before = buildMonthGrid(2026, Month.DECEMBER, listOf(second, first), emptyList(), emptyList(), today = dec(7))
        assertThat(before.rows.map { it.habit.habit.id }).containsExactly("a", "b").inOrder()
        assertThat(before.rows.first().archived).isFalse()

        val after = buildMonthGrid(2026, Month.DECEMBER, listOf(second, first), emptyList(), emptyList(), today = dec(8))
        assertThat(after.rows.map { it.habit.habit.id }).containsExactly("b", "a").inOrder()
        assertThat(after.rows.last().archived).isTrue()
    }

    @Test
    fun `sueno alineado con el dia en que uno se despierta y momentos por dia`() {
        val h = habit()
        val reviews = listOf(
            review(NOV30, sleep = 6f),
            review(dec(6), sleep = 7.5f),
        )
        val notes = listOf(DayNote(NOV30, "Fuera de mes"), DayNote(dec(6), "Concierto"))
        val grid = buildMonthGrid(2026, Month.DECEMBER, listOf(h), emptyList(), reviews, today = dec(9), notes = notes)
        assertThat(grid.sleep[0]).isEqualTo(6f) // noche del 30/11 al 1/12
        assertThat(grid.sleep[6]).isEqualTo(7.5f) // noche del 6 al 7
        assertThat(grid.sleep[5]).isNull()
        assertThat(grid.moments).containsExactly(dec(6), "Concierto")
        // Una revisión confirmada cierra su día: el 6 sin registro pasa a fallado.
        assertThat(grid.rows.single().cells[5]).isEqualTo(CellState.MISSED)
    }

    @Test
    fun `sin habitos ni registros el mes sale vacio`() {
        val grid = buildMonthGrid(2026, Month.DECEMBER, emptyList(), emptyList(), emptyList(), today = dec(9))
        assertThat(grid.days).hasSize(31)
        assertThat(grid.rows).isEmpty()
        assertThat(grid.sleep).hasSize(31)
        assertThat(grid.sleep.all { it == null }).isTrue()
        assertThat(grid.moments).isEmpty()
    }

    @Test
    fun `cuadricula de diciembre y enero en la semana que cruza el año`() {
        // Alta el lunes 28/12, diario. Hoy: sábado 2/1/2027 (ayer, el 1, sigue abierto).
        val h = habit(createdOn = LocalDate(2026, 12, 28))
        val logs = listOf(dec(29), dec(31), LocalDate(2027, 1, 1)).map { logOf(h, it) }
        val reviews = listOf(review(dec(31), sleep = 7f))
        val notes = listOf(DayNote(dec(31), "Nochevieja"))
        val today = LocalDate(2027, 1, 2)

        val december = buildMonthGrid(2026, Month.DECEMBER, listOf(h), logs, reviews, today, notes)
        val decCells = december.rows.single().cells
        assertThat(decCells.subList(27, 31)).containsExactly(
            CellState.MISSED,
            CellState.DONE,
            CellState.MISSED,
            CellState.DONE,
        ).inOrder()
        assertThat(december.rows.single().percent).isEqualTo(50)
        assertThat(december.moments).containsExactly(dec(31), "Nochevieja")
        assertThat(december.sleep[30]).isNull() // la noche del 31 al 1 se dibuja en enero

        val january = buildMonthGrid(2027, Month.JANUARY, listOf(h), logs, reviews, today, notes)
        assertThat(january.rows.single().cells.take(3)).containsExactly(
            CellState.DONE,
            CellState.PENDING,
            CellState.FUTURE,
        ).inOrder()
        assertThat(january.sleep[0]).isEqualTo(7f)
        assertThat(january.moments).isEmpty()
    }

    @Test
    fun `un habito archivado el mismo dia del alta solo ocupa fila si tiene registros`() {
        // Nunca estuvo programado (D-002): sin registros, su fila serían solo puntos de «no programado».
        val empty = habit(id = "e", createdOn = dec(7), archivedOn = dec(7))
        val logged = habit(id = "l", createdOn = dec(7), archivedOn = dec(7))
        val grid = buildMonthGrid(2026, Month.DECEMBER, listOf(empty, logged), listOf(logOf(logged, dec(7))), emptyList(), today = dec(9))
        assertThat(grid.rows.map { it.habit.habit.id }).containsExactly("l")
        assertThat(grid.rows.single().cells[6]).isEqualTo(CellState.DONE)
    }
}
