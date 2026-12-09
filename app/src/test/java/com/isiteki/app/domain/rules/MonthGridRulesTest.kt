package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.PendingHabitChange
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.WEEKDAYS
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import com.isiteki.app.testing.review
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Test

// Estados de celda de Mes (D-031). Hoy = miércoles 2026-12-09; el 5 y el 6 son sábado y domingo.
class MonthGridRulesTest {

    private val today = dec(9)
    private val december = YearMonth(2026, 12)

    private fun cell(
        date: LocalDate,
        item: com.isiteki.app.domain.model.HabitWithSchedules = habit(days = WEEKDAYS),
        done: Set<LocalDate> = emptySet(),
        skipped: Set<LocalDate> = emptySet(),
        reviewed: Set<LocalDate> = emptySet(),
    ) = monthCell(item, date, today, done, skipped, reviewed)

    @Test
    fun `los seis estados de un habito de dias fijos`() {
        assertThat(cell(dec(4), done = setOf(dec(4)))).isEqualTo(MonthCell.DONE)
        assertThat(cell(dec(5))).isEqualTo(MonthCell.NOT_DUE) // sábado
        assertThat(cell(dec(3), skipped = setOf(dec(3)))).isEqualTo(MonthCell.SKIPPED)
        assertThat(cell(dec(3))).isEqualTo(MonthCell.MISSED)
        assertThat(cell(dec(9))).isEqualTo(MonthCell.PENDING) // hoy
        assertThat(cell(dec(8))).isEqualTo(MonthCell.PENDING) // ayer sin revisión
        assertThat(cell(dec(8), reviewed = setOf(dec(8)))).isEqualTo(MonthCell.MISSED) // ayer cerrado
        assertThat(cell(dec(10))).isEqualTo(MonthCell.FUTURE)
        assertThat(cell(dec(12))).isEqualTo(MonthCell.NOT_DUE) // sábado futuro: gris, como en el cuaderno
    }

    @Test
    fun `un registro manda sobre quitado y un quitado abierto sigue saliendo quitado`() {
        assertThat(cell(dec(9), done = setOf(dec(9)), skipped = setOf(dec(9)))).isEqualTo(MonthCell.DONE)
        assertThat(cell(dec(9), skipped = setOf(dec(9)))).isEqualTo(MonthCell.SKIPPED)
        // Un registro futuro (D-011) no se pinta hasta su día.
        assertThat(cell(dec(10), done = setOf(dec(10)))).isEqualTo(MonthCell.FUTURE)
    }

    @Test
    fun `habito creado a mitad de mes no toca antes del alta`() {
        val item = habit(createdOn = dec(7))
        assertThat(cell(dec(6), item)).isEqualTo(MonthCell.NOT_DUE)
        assertThat(cell(dec(7), item)).isEqualTo(MonthCell.MISSED)
        assertThat(isInMonth(item, december, emptyList(), today)).isTrue()
        assertThat(isInMonth(habit(createdOn = LocalDate(2027, 1, 1)), december, emptyList(), today)).isFalse()
    }

    @Test
    fun `habito archivado no toca desde el archivo y no sale en los meses siguientes`() {
        val item = habit(createdOn = dec(1), archivedOn = dec(4))
        assertThat(cell(dec(3), item)).isEqualTo(MonthCell.MISSED)
        assertThat(cell(dec(4), item)).isEqualTo(MonthCell.NOT_DUE)
        assertThat(cell(dec(4), item, done = setOf(dec(4)))).isEqualTo(MonthCell.DONE) // el pasado registrado se ve
        assertThat(isInMonth(item, december, emptyList(), today)).isTrue()
        assertThat(isInMonth(item, YearMonth(2027, 1), emptyList(), today)).isFalse()
        assertThat(isInMonth(habit(createdOn = dec(1), archivedOn = dec(1)), december, emptyList(), today)).isFalse() // nunca existió
        assertThat(isInMonth(habit(createdOn = LocalDate(2026, 11, 1), archivedOn = dec(1)), december, emptyList(), today)).isFalse()
    }

    @Test
    fun `un semanal vale cualquier dia y nunca falla`() {
        val weekly = habit(timesPerWeek = 2)
        assertThat(cell(dec(5), weekly)).isEqualTo(MonthCell.AVAILABLE) // sábado cerrado sin registro
        assertThat(cell(dec(5), weekly, done = setOf(dec(5)))).isEqualTo(MonthCell.DONE)
        assertThat(cell(dec(9), weekly)).isEqualTo(MonthCell.PENDING)
        assertThat(cell(dec(10), weekly)).isEqualTo(MonthCell.FUTURE)
        assertThat(cell(dec(3), weekly, skipped = setOf(dec(3)))).isEqualTo(MonthCell.SKIPPED)
        val cells = monthCells(weekly, december, today, listOf(logOf(weekly, dec(5))), emptyList(), emptyList())
        assertThat(cells).doesNotContain(MonthCell.MISSED)
        assertThat(monthPercent(weekly, december, cells, today, emptySet())).isNull()
    }

    @Test
    fun `celdas del mes con registros, quitados y revisiones de todas las fuentes`() {
        val item = habit(days = WEEKDAYS)
        val other = habit("x")
        val logs = listOf(logOf(item, dec(1)), logOf(other, dec(2)))
        val plans = listOf(DayPlan("h1", dec(2), skipped = true), DayPlan("h1", dec(3), minutes = 40))
        val cells = monthCells(item, december, today, logs, plans, listOf(review(dec(8))))

        assertThat(cells).hasSize(31)
        assertThat(cells.take(9)).containsExactly(
            MonthCell.DONE, // 1 martes
            MonthCell.SKIPPED, // 2
            MonthCell.MISSED, // 3: un plan sin quitar no cambia nada
            MonthCell.MISSED, // 4
            MonthCell.NOT_DUE, // 5 sábado
            MonthCell.NOT_DUE, // 6 domingo
            MonthCell.MISSED, // 7
            MonthCell.MISSED, // 8: cerrado por la revisión
            MonthCell.PENDING, // 9 hoy
        ).inOrder()
        // 1 cumplido de 6 días cerrados que tocaban (el quitado cerrado cuenta como no cumplido).
        assertThat(monthPercent(item, december, cells, today, setOf(dec(8)))).isEqualTo(17)
    }

    @Test
    fun `sin dias cerrados el porcentaje no existe`() {
        val item = habit(createdOn = dec(9))
        val cells = monthCells(item, december, today, emptyList(), emptyList(), emptyList())
        assertThat(monthPercent(item, december, cells, today, emptySet())).isNull()
    }

    @Test
    fun `columnas agrupadas por tipo en orden CUMPLIR SIEMPRE, ME GUSTARIA, EVITAR`() {
        val avoid = habit("a", type = HabitType.AVOID)
        val want = habit("w", type = HabitType.ASPIRATIONAL)
        val must2 = habit("m2").let { it.copy(habit = it.habit.copy(sortOrder = 2)) }
        val must1 = habit("m1").let { it.copy(habit = it.habit.copy(sortOrder = 1)) }
        val gone = habit("g", type = HabitType.ASPIRATIONAL, archivedOn = LocalDate(2026, 11, 30))

        val groups = monthColumnGroups(listOf(avoid, want, must2, must1, gone), december, emptyList(), today)

        assertThat(groups.map { it.type }).containsExactly(HabitType.NON_NEGOTIABLE, HabitType.ASPIRATIONAL, HabitType.AVOID).inOrder()
        assertThat(groups[0].habits.map { it.habit.id }).containsExactly("m1", "m2").inOrder()
        assertThat(groups[1].habits.map { it.habit.id }).containsExactly("w")
        assertThat(monthColumnGroups(listOf(want), december, emptyList(), today).map { it.type }).containsExactly(HabitType.ASPIRATIONAL)
    }

    // ---- Correcciones de la revisión de Codex (docs/audit/codex-fase6-review-2026-12-09.md) ----

    @Test
    fun `Codex 3 - un habito registrado y archivado el mismo dia conserva su columna`() {
        val jan2027 = YearMonth(2027, 1)
        val jan1 = LocalDate(2027, 1, 1)
        // Marco el 1 de enero y lo archivo con efecto ese mismo día.
        val item = habit(createdOn = dec(1), archivedOn = jan1)
        val logs = listOf(logOf(item, jan1))
        assertThat(isInMonth(item, jan2027, emptyList(), jan1)).isFalse() // sin registro no sale
        assertThat(isInMonth(item, jan2027, logs, jan1)).isTrue()
        assertThat(monthColumnGroups(listOf(item), jan2027, logs, jan1).single().habits.single().habit.id).isEqualTo("h1")
        assertThat(monthCells(item, jan2027, jan1, logs, emptyList(), emptyList()).first()).isEqualTo(MonthCell.DONE)
        // Crear, cumplir y archivar el mismo día a mitad de mes.
        val sameDay = habit("s", createdOn = dec(5), archivedOn = dec(5))
        val sameDayLogs = listOf(logOf(sameDay, dec(5)))
        assertThat(monthColumnGroups(listOf(sameDay), december, sameDayLogs, today).flatMap { it.habits }).hasSize(1)
        // Un registro futuro (D-011) aún no la hace salir.
        assertThat(isInMonth(sameDay, december, sameDayLogs, dec(4))).isFalse()
    }

    @Test
    fun `Codex 8 - el porcentaje cuenta solo los dias fijos y un semanal todo el mes da veces`() {
        val daily = habit(createdOn = NOV30)
        // Diario con 20 cumplimientos que pasa a 2/sem el lunes 28.
        val mixed = daily.copy(schedules = daily.schedules + HabitSchedule("h1", dec(28), Cadence.TimesPerWeek(2)))
        val logs = (1..20).map { logOf(mixed, dec(it)) }
        val end = dec(31)
        val cells = monthCells(mixed, december, end, logs, emptyList(), emptyList())
        // 20 de los 27 días fijos (1 al 27), todos cerrados; los semanales no cuentan.
        assertThat(monthPercent(mixed, december, cells, end, emptySet())).isEqualTo(74)
        assertThat(cells[27]).isEqualTo(MonthCell.AVAILABLE) // 28: semanal cerrado sin marca
        assertThat(isWeeklyAllMonth(mixed, december)).isFalse()
        // Semanal todo el mes: sin %, con las veces.
        val weekly = habit("w", createdOn = NOV30, timesPerWeek = 2)
        val weeklyCells = monthCells(weekly, december, end, (1..6).map { logOf(weekly, dec(it * 3)) }, emptyList(), emptyList())
        assertThat(monthPercent(weekly, december, weeklyCells, end, emptySet())).isNull()
        assertThat(isWeeklyAllMonth(weekly, december)).isTrue()
        assertThat(timesThisMonth(6)).isEqualTo("6 veces este mes")
        assertThat(timesThisMonth(1)).isEqualTo("1 vez este mes")
    }

    @Test
    fun `las columnas se rotulan con los valores del mes que se ve`() {
        val jan1 = LocalDate(2027, 1, 1)
        val item = habit(createdOn = dec(1)).let {
            it.copy(habit = it.habit.copy(pending = PendingHabitChange(jan1, title = "Correr", type = HabitType.ASPIRATIONAL)))
        }
        val inDecember = monthColumnGroups(listOf(item), december, emptyList(), dec(26)).single()
        assertThat(inDecember.type).isEqualTo(HabitType.NON_NEGOTIABLE)
        assertThat(inDecember.habits.single().habit.title).isEqualTo("Hábito h1")
        val inJanuary = monthColumnGroups(listOf(item), YearMonth(2027, 1), emptyList(), dec(26)).single()
        assertThat(inJanuary.type).isEqualTo(HabitType.ASPIRATIONAL)
        assertThat(inJanuary.habits.single().habit.title).isEqualTo("Correr")
        assertThat(monthReferenceDate(december, LocalDate(2027, 2, 3))).isEqualTo(dec(31))
    }

    @Test
    fun `lo mejor del dia se escribe hoy y ayer abierto, nunca antes ni cerrado`() {
        assertThat(checkDayNote(dec(9), today, emptySet())).isEqualTo(DayNoteCheck.OK)
        assertThat(checkDayNote(dec(8), today, emptySet())).isEqualTo(DayNoteCheck.OK)
        assertThat(checkDayNote(dec(8), today, setOf(dec(8)))).isEqualTo(DayNoteCheck.CLOSED)
        assertThat(checkDayNote(dec(7), today, emptySet())).isEqualTo(DayNoteCheck.OUT_OF_WINDOW)
        assertThat(checkDayNote(dec(10), today, emptySet())).isEqualTo(DayNoteCheck.OUT_OF_WINDOW)
    }
}
