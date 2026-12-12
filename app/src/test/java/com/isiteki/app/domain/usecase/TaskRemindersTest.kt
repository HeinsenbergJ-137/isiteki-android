package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Task
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.repository.TaskResult
import com.isiteki.app.domain.repository.TaskSchedule
import com.isiteki.app.domain.rules.ReminderKind
import com.isiteki.app.domain.rules.ReminderTarget
import com.isiteki.app.domain.rules.liveTaskReminders
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeReminderScheduler
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Test

// Avisos de tareas (D-041) con un planificador falso. Hoy = miércoles 2026-12-09, Madrid, 06:00.
// «Entrenar» no tiene hora: los únicos avisos con hora son los de las tareas.
class TaskRemindersTest {
    private val zone = TimeZone.of("Europe/Madrid")
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val scheduler = FakeReminderScheduler()
    private val settings = FakeSettings(LocalSettings(plannedDates = setOf(dec(9))))
    private val reschedule = RescheduleReminders(repos.journal, repos.plan, repos.task, settings, dates, scheduler, { zone })
    private val actions = ReminderActions(repos.plan, repos.log, repos.task, reschedule) { zone }

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Instant = LocalDateTime(date, LocalTime(hour, minute)).toInstant(zone)

    private fun setNow(instant: Instant) {
        dates.millis = instant.toEpochMilliseconds() - 1
    }

    private suspend fun setUp() {
        assertThat(repos.profile.completeOnboarding(onboardingInput())).isInstanceOf(SetupResult.Ok::class.java)
        setNow(at(dec(9), 6))
    }

    private suspend fun add(title: String, date: LocalDate?, time: LocalTime?): Task = (
        repos.task.add(
            title,
            date,
            time,
        ) as TaskResult.Ok
        ).task

    /** Lo que anunciaba el aviso de las 09:00 de hoy. */
    private val nine = TaskSchedule(dec(9), LocalTime(9, 0))

    private suspend fun taskIds() = reschedule().filter { it.kind == ReminderKind.TASK }.map { it.id }

    @Test
    fun `una tarea con hora avisa a su hora y abre TAREAS`() = runTest {
        setUp()
        val task = add("Llamar al banco", dec(9), LocalTime(9, 0))
        val reminder = reschedule().single { it.kind == ReminderKind.TASK }
        assertThat(reminder.id).isEqualTo("task|${task.id}|2026-12-09")
        assertThat(reminder.title).isEqualTo("Llamar al banco · 09:00")
        assertThat(reminder.taskId).isEqualTo(task.id)
        assertThat(reminder.target).isEqualTo(ReminderTarget.TASKS)
        assertThat(scheduler.alarms[reminder.id]).isEqualTo(at(dec(9), 9))
    }

    @Test
    fun `sin hora, en el inbox, con la hora ya pasada o fuera de las 36 h no avisa`() = runTest {
        setUp()
        add("Sin hora", dec(9), null)
        add("Inbox", null, null)
        add("Ya pasó", dec(9), LocalTime(5, 0))
        add("Lejos", dec(12), LocalTime(9, 0))
        val tomorrow = add("Mañana", dec(10), LocalTime(8, 0))
        assertThat(taskIds()).containsExactly("task|${tomorrow.id}|2026-12-10")
    }

    @Test
    fun `completar, borrar o devolver al inbox cancela su alarma`() = runTest {
        setUp()
        val a = add("A", dec(9), LocalTime(9, 0))
        val b = add("B", dec(9), LocalTime(10, 0))
        val c = add("C", dec(9), LocalTime(11, 0))
        assertThat(taskIds()).hasSize(3)
        repos.task.setDone(a.id, true)
        repos.task.delete(b.id)
        repos.task.update(c.id, "C", null, null)
        assertThat(taskIds()).isEmpty()
        assertThat(scheduler.cancelled).containsExactly("task|${a.id}|2026-12-09", "task|${b.id}|2026-12-09", "task|${c.id}|2026-12-09")
    }

    @Test
    fun `HECHO del aviso completa la tarea y un segundo toque no escribe`() = runTest {
        setUp()
        val task = add("Llamar", dec(9), LocalTime(9, 0))
        reschedule()
        assertThat(actions.taskDone(task.id, nine)).isInstanceOf(TaskResult.Ok::class.java)
        assertThat(scheduler.alarms).doesNotContainKey("task|${task.id}|2026-12-09")
        assertThat(actions.taskDone(task.id, nine)).isInstanceOf(TaskResult.Unchanged::class.java)
        repos.task.delete(task.id)
        assertThat(actions.taskDone(task.id, nine)).isEqualTo(TaskResult.NotFound)
    }

    @Test
    fun `mas 10 min mueve la alarma y nunca pasa de las 23 50`() = runTest {
        setUp()
        val task = add("Llamar", dec(9), LocalTime(9, 0))
        setNow(at(dec(9), 9, 1))
        assertThat(actions.taskSnooze(task.id, nine)).isInstanceOf(TaskResult.Ok::class.java)
        assertThat(scheduler.alarms["task|${task.id}|2026-12-09"]).isEqualTo(at(dec(9), 9, 10))
        // Dos entregas del mismo botón: la segunda caduca y la alarma sigue a las 09:10.
        assertThat(actions.taskSnooze(task.id, nine)).isEqualTo(TaskResult.Stale)
        assertThat(scheduler.alarms["task|${task.id}|2026-12-09"]).isEqualTo(at(dec(9), 9, 10))

        val late = add("Tarde", dec(9), LocalTime(23, 45))
        setNow(at(dec(9), 23, 46))
        val lateAt = TaskSchedule(dec(9), LocalTime(23, 45))
        assertThat((actions.taskSnooze(late.id, lateAt) as TaskResult.Ok).task.dueTime).isEqualTo(LocalTime(23, 50))
        setNow(at(dec(9), 23, 51))
        assertThat(actions.taskSnooze(late.id, lateAt.copy(time = LocalTime(23, 50)))).isEqualTo(TaskResult.Locked)
    }

    @Test
    fun `una alarma de una tarea movida ya no es la vigente`() = runTest {
        setUp()
        val task = add("Llamar", dec(9), LocalTime(9, 0))
        val id = "task|${task.id}|2026-12-09"
        repos.task.update(task.id, "Llamar", dec(9), LocalTime(12, 0))
        setNow(at(dec(9), 9))
        assertThat(reschedule.findDelivery(id, dec(9), at(dec(9), 9), RescheduleReminders.DEFAULT_MODE)).isNull()
        setNow(at(dec(9), 12))
        assertThat(reschedule.findDelivery(id, dec(9), at(dec(9), 12), RescheduleReminders.DEFAULT_MODE)?.taskId).isEqualTo(task.id)
    }

    @Test
    fun `una alarma de las 23 58 que llega pasada la medianoche ya no suena`() = runTest {
        setUp()
        val task = add("Tarde", dec(9), LocalTime(23, 58))
        val id = "task|${task.id}|2026-12-09"
        // A su hora, sí.
        setNow(at(dec(9), 23, 59))
        assertThat(reschedule.findDelivery(id, dec(9), at(dec(9), 23, 58), RescheduleReminders.DEFAULT_MODE)).isNotNull()
        // Cinco minutos tarde y ya es día 10: la tarea está en ATRASADAS, el aviso no se muestra.
        dates.set(dec(10))
        setNow(at(dec(10), 0, 3))
        assertThat(reschedule.findDelivery(id, dec(9), at(dec(9), 23, 58), RescheduleReminders.DEFAULT_MODE)).isNull()
    }

    @Test
    fun `los avisos de tarea vigentes son los de las abiertas con dia y hora`() = runTest {
        setUp()
        val a = add("A", dec(9), LocalTime(9, 0))
        val done = add("Hecha", dec(9), LocalTime(10, 0))
        add("Sin hora", dec(9), null)
        add("Inbox", null, null)
        repos.task.setDone(done.id, true)
        val live = liveTaskReminders(repos.task.observeTasks().first())
        assertThat(live).containsExactly("task|${a.id}|2026-12-09", LocalTime(9, 0))
    }
}
