package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Task
import com.isiteki.app.testing.dec
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Test

// Tareas e inbox (D-041). Hoy es el jueves 10/12/2026; el 7 es lunes y el 12, sábado.
class TaskRulesTest {

    private val today = dec(10)

    private fun task(
        id: String,
        due: LocalDate? = null,
        time: LocalTime? = null,
        done: LocalDate? = null,
        created: Long = 0,
    ) = Task(id = id, title = "Tarea $id", createdOn = dec(1), dueDate = due, dueTime = time, completedOn = done, createdAtMillis = created)

    @Test
    fun `el estado sale de la fecha y de si esta hecha`() {
        assertThat(taskStatus(task("a"), today)).isEqualTo(TaskStatus.INBOX)
        assertThat(taskStatus(task("a", due = today), today)).isEqualTo(TaskStatus.SCHEDULED)
        assertThat(taskStatus(task("a", due = dec(20)), today)).isEqualTo(TaskStatus.SCHEDULED)
        assertThat(taskStatus(task("a", due = dec(9)), today)).isEqualTo(TaskStatus.OVERDUE)
        assertThat(taskStatus(task("a", due = dec(9), done = today), today)).isEqualTo(TaskStatus.DONE)
    }

    @Test
    fun `una tarea de ayer pasa a atrasada al cambiar de dia y no se mueve sola`() {
        val t = task("a", due = today)
        assertThat(taskStatus(t, dec(11))).isEqualTo(TaskStatus.OVERDUE)
        assertThat(tasksDueOn(listOf(t), dec(11))).isEmpty()
        assertThat(overdueTasks(listOf(t), dec(11))).containsExactly(t)
    }

    @Test
    fun `el titulo no puede quedar vacio y tiene como mucho 80 grafemas`() {
        assertThat(validateTask("   ", null, null, today)).containsExactly(TaskError.EMPTY_TITLE)
        assertThat(validateTask("  ${"a".repeat(80)}  ", null, null, today)).isEmpty()
        assertThat(validateTask("a".repeat(81), null, null, today)).containsExactly(TaskError.TITLE_TOO_LONG)
        // 80 grafemas que pasan de 640 puntos de código no caben en la nube (O-010): familia con tonos de piel.
        val family = "\uD83D\uDC68\uD83C\uDFFB\u200D\uD83D\uDC69\uD83C\uDFFD\u200D\uD83D\uDC67\uD83C\uDFFF\u200D\uD83D\uDC66\uD83C\uDFFE"
        assertThat(family.codePointCount(0, family.length) * 80).isGreaterThan(TASK_TITLE_STORED_MAX)
        assertThat(validateTask(family.repeat(80), null, null, today)).containsExactly(TaskError.TITLE_TOO_LONG)
        assertThat(validateTask(family.repeat(10), null, null, today)).isEmpty()
        assertThat(validateTask("📌".repeat(80), null, null, today)).isEmpty()
        assertThat(taskTitleInput("a".repeat(100))).hasLength(80)
        assertThat(taskTitleInput("uno\ndos")).isEqualTo("uno dos")
    }

    @Test
    fun `no se programa en el pasado, pero una atrasada conserva su fecha al editarla`() {
        assertThat(validateTask("Llamar", dec(9), null, today)).containsExactly(TaskError.PAST_DATE)
        assertThat(validateTask("Llamar", today, null, today)).isEmpty()
        assertThat(validateTask("Llamar al banco", dec(9), null, today, previousDate = dec(9))).isEmpty()
        // Mover una atrasada a otro día pasado tampoco vale.
        assertThat(validateTask("Llamar", dec(8), null, today, previousDate = dec(9))).containsExactly(TaskError.PAST_DATE)
    }

    @Test
    fun `una hora necesita fecha`() {
        assertThat(validateTask("Llamar", null, LocalTime(9, 0), today)).containsExactly(TaskError.TIME_WITHOUT_DATE)
        assertThat(validateTask("Llamar", today, LocalTime(9, 0), today)).isEmpty()
    }

    @Test
    fun `el tope de abiertas solo se mira al crear o reabrir`() {
        assertThat(validateTask("Una más", null, null, today, otherOpen = TASKS_OPEN_MAX - 1)).isEmpty()
        assertThat(validateTask("Una más", null, null, today, otherOpen = TASKS_OPEN_MAX)).containsExactly(TaskError.TOO_MANY)
        assertThat(validateTask("Una más", null, null, today, otherOpen = null)).isEmpty()
    }

    @Test
    fun `solo se desmarca el dia en que se completo`() {
        assertThat(canReopen(task("a", done = today), today)).isTrue()
        assertThat(canReopen(task("a", done = dec(9)), today)).isFalse()
        assertThat(canReopen(task("a"), today)).isFalse()
        // Reloj que retrocede: completada «mañana», sigue hecha y no se reabre.
        assertThat(canReopen(task("a", done = dec(11)), today)).isFalse()
        assertThat(taskStatus(task("a", due = today, done = dec(11)), today)).isEqualTo(TaskStatus.DONE)
    }

    @Test
    fun `atajos de un jueves - hoy, manana, sabado y lunes`() {
        assertThat(quickDates(today)).containsExactly(
            QuickDate.TODAY to dec(10),
            QuickDate.TOMORROW to dec(11),
            QuickDate.WEEKEND to dec(12),
            QuickDate.NEXT_WEEK to dec(14),
        ).inOrder()
    }

    @Test
    fun `atajos de viernes, sabado y domingo no repiten fecha`() {
        // Viernes: el sábado ya es «mañana».
        assertThat(quickDates(dec(11)).map { it.first })
            .containsExactly(QuickDate.TODAY, QuickDate.TOMORROW, QuickDate.NEXT_WEEK).inOrder()
        // Sábado: «fin de semana» sería dentro de 7 días; se ofrece (el siguiente), mañana es domingo.
        assertThat(quickDates(dec(12))).containsExactly(
            QuickDate.TODAY to dec(12),
            QuickDate.TOMORROW to dec(13),
            QuickDate.WEEKEND to dec(19),
            QuickDate.NEXT_WEEK to dec(14),
        ).inOrder()
        // Domingo: sin fin de semana, y el lunes ya es «mañana».
        assertThat(quickDates(dec(13))).containsExactly(QuickDate.TODAY to dec(13), QuickDate.TOMORROW to dec(14)).inOrder()
    }

    @Test
    fun `los atajos cruzan el mes y el anio`() {
        // Jueves 31/12/2026.
        assertThat(quickDates(dec(31)).map { it.second })
            .containsExactly(dec(31), LocalDate(2027, 1, 1), LocalDate(2027, 1, 2), LocalDate(2027, 1, 4)).inOrder()
    }

    @Test
    fun `el inbox muestra lo ultimo capturado arriba y nada con fecha ni hecho`() {
        val tasks = listOf(
            task("vieja", created = 1),
            task("nueva", created = 2),
            task("programada", due = today),
            task("hecha", done = today),
        )
        assertThat(inboxTasks(tasks).map { it.id }).containsExactly("nueva", "vieja").inOrder()
    }

    @Test
    fun `la agenda de un dia va por hora y despues lo que no tiene hora`() {
        val tasks = listOf(
            task("sin-hora", due = today, created = 1),
            task("tarde", due = today, time = LocalTime(18, 0)),
            task("pronto", due = today, time = LocalTime(8, 30)),
            task("otro-dia", due = dec(11)),
            task("hecha", due = today, done = today),
        )
        assertThat(tasksDueOn(tasks, today).map { it.id }).containsExactly("pronto", "tarde", "sin-hora").inOrder()
        assertThat(tasksDoneOn(tasks, today).map { it.id }).containsExactly("hecha")
    }

    @Test
    fun `las atrasadas van de la mas antigua a la mas reciente`() {
        val tasks = listOf(task("ayer", due = dec(9)), task("lunes", due = dec(7)), task("hoy", due = today), task("inbox"))
        assertThat(overdueTasks(tasks, today).map { it.id }).containsExactly("lunes", "ayer").inOrder()
    }

    @Test
    fun `lo proximo se agrupa por dia, sin hoy ni lo hecho`() {
        val tasks = listOf(
            task("b", due = dec(12)),
            task("a", due = dec(11), time = LocalTime(9, 0)),
            task("c", due = dec(11)),
            task("hoy", due = today),
            task("hecha", due = dec(11), done = today),
            task("enero", due = LocalDate(2027, 1, 2)),
        )
        val days = upcomingTaskDays(tasks, today)
        assertThat(days.map { it.date }).containsExactly(dec(11), dec(12), LocalDate(2027, 1, 2)).inOrder()
        assertThat(days.first().tasks.map { it.id }).containsExactly("a", "c").inOrder()
    }

    @Test
    fun `la cuenta de hoy suma hechas hoy, las de hoy y las atrasadas, sin el inbox`() {
        val tasks = listOf(
            task("hecha", due = today, done = today),
            task("hecha-atrasada", due = dec(8), done = today),
            task("hecha-ayer", due = dec(9), done = dec(9)),
            task("hoy", due = today),
            task("atrasada", due = dec(9)),
            task("manana", due = dec(11)),
            task("inbox"),
        )
        val count = taskDayCount(tasks, today)
        assertThat(count).isEqualTo(TaskDayCount(done = 2, total = 4))
        assertThat(taskDoneLine(count)).isEqualTo("2 de 4 hoy.")
        assertThat(taskDayCount(listOf(task("inbox")), today).isEmpty).isTrue()
    }

    @Test
    fun `mas 10 min mueve la hora de la tarea y nunca hacia atras ni de dia`() {
        val t = task("a", due = today, time = LocalTime(9, 0))
        assertThat(taskSnoozedTime(t, LocalTime(9, 0))).isEqualTo(LocalTime(9, 10))
        // El aviso se tocó tarde: 10 minutos desde ahora.
        assertThat(taskSnoozedTime(t, LocalTime(9, 30))).isEqualTo(LocalTime(9, 40))
        assertThat(taskSnoozedTime(task("a", due = today, time = LocalTime(23, 50)), LocalTime(23, 55))).isNull()
        assertThat(taskSnoozedTime(task("a", due = today), LocalTime(9, 0))).isNull()
        assertThat(taskSnoozedTime(t.copy(completedOn = today), LocalTime(9, 0))).isNull()
    }

    @Test
    fun `el id del aviso de una tarea es estable`() {
        assertThat(taskReminderId("t1", today)).isEqualTo("task|t1|2026-12-10")
    }
}
