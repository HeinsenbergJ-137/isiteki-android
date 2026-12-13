package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeReminderScheduler
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.onboardingInput
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Test

// Entrega de las alarmas (D-029, Codex F4) y modo prueba con la hora repetida (D-019, Codex F5).
class ReminderDeliveryTest {
    private val zone = TimeZone.of("Europe/Madrid")
    private val scheduler = FakeReminderScheduler()

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Instant = LocalDateTime(date, LocalTime(hour, minute)).toInstant(zone)

    /** Base con «Leer» diario a [time], creado hoy; devuelve el id y los repositorios. */
    private suspend fun seed(dates: FakeDateProvider, time: LocalTime): Pair<String, FakeDatabase.Repos> {
        val repos = FakeDatabase().repositories(dates)
        repos.profile.completeOnboarding(onboardingInput())
        repos.habit.create(HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 30, EVERY_DAY, startTime = time))
        val id = repos.habit.observeHabits().first().first { it.habit.title == "Leer" }.habit.id
        return id to repos
    }

    private fun reschedule(
        repos: FakeDatabase.Repos,
        dates: FakeDateProvider,
        today: LocalDate,
        offset: Int = 0,
        realNow: Instant? = null,
    ) = RescheduleReminders(
        repos.journal,
        repos.plan,
        repos.task,
        FakeSettings(LocalSettings(plannedDates = setOf(today))),
        dates,
        scheduler,
        { zone },
        { offset },
        realNow?.let { now -> { now } },
        mode = "TEST",
    )

    @Test
    fun `una alarma antigua o de otro modo no muestra el aviso`() = runTest {
        val today = LocalDate(2026, 12, 9)
        val dates = FakeDateProvider(today)
        val (leer, repos) = seed(dates, LocalTime(7, 0))
        val reminders = reschedule(repos, dates, today)
        val id = "habit|$leer|2026-12-09"
        dates.millis = at(today, 7).toEpochMilliseconds()
        assertThat(reminders.findDelivery(id, today, at(today, 7), "TEST")).isNotNull()
        assertThat(reminders.findDelivery(id, today, at(today, 7), "REAL")).isNull()
        // La entrega de las 07:00 llega después de mover el hábito a las 09:00: no se adelanta el aviso.
        repos.plan.save(DayPlan(leer, today, startTime = LocalTime(9, 0)))
        assertThat(reminders.findDelivery(id, today, at(today, 7), "TEST")).isNull()
        dates.millis = at(today, 9, 5).toEpochMilliseconds()
        assertThat(reminders.findDelivery(id, today, at(today, 9), "TEST")?.title).isEqualTo("Leer · 09:00")
        // Una entrega que llega al día siguiente caduca.
        dates.millis = (at(today, 9) + 24.hours).toEpochMilliseconds()
        assertThat(reminders.findDelivery(id, today, at(today, 9), "TEST")).isNull()
        dates.millis = (at(today, 9) + 20.minutes).toEpochMilliseconds()
        assertThat(reminders.findDelivery(id, today, at(today, 9), "TEST")).isNull()
    }

    @Test
    fun `en modo prueba la hora repetida se programa en la ocurrencia futura`() = runTest {
        // Madrid, 25 oct 2026: de 02:00 a 02:59 se repite. Reloj real: segundas 02:15; simulado: +1 día.
        val simulated = LocalDate(2026, 10, 26)
        val dates = FakeDateProvider(simulated)
        val (leer, repos) = seed(dates, LocalTime(2, 30))
        dates.millis = at(simulated, 2, 15).toEpochMilliseconds()
        val realNow = Instant.parse("2026-10-25T01:15:00Z")
        val list = reschedule(repos, dates, simulated, offset = 1, realNow = realNow)()
        val id = "habit|$leer|2026-10-26"
        assertThat(list.map { it.id }).contains(id)
        assertThat(scheduler.alarms[id]).isEqualTo(Instant.parse("2026-10-25T01:30:00Z"))
        assertThat(scheduler.alarms.values.all { it > realNow }).isTrue()
        assertThat(scheduler.refreshAt).isEqualTo(realNow + RescheduleReminders.REFRESH_HOURS.hours)
    }

    @Test
    fun `O-006 - una tarea y un habito de la hora repetida creados entre las dos 02-30 avisan en las segundas`() = runTest {
        // Madrid, 25 oct 2026, sin fecha simulada: son las segundas 02:15 y las primeras 02:30 ya pasaron.
        val fold = LocalDate(2026, 10, 25)
        val dates = FakeDateProvider(fold)
        val (leer, repos) = seed(dates, LocalTime(2, 30))
        repos.task.add("Sacar la basura", fold, LocalTime(2, 30))
        val task = repos.task.observeTasks().first().single()
        val second = Instant.parse("2026-10-25T01:30:00Z")
        dates.millis = Instant.parse("2026-10-25T01:15:00Z").toEpochMilliseconds()
        val reminders = reschedule(repos, dates, fold)
        val list = reminders()
        val habitId = "habit|$leer|2026-10-25"
        val taskId = "task|${task.id}|2026-10-25"
        assertThat(list.map { it.id }).containsAtLeast(habitId, taskId)
        assertThat(scheduler.alarms[habitId]).isEqualTo(second)
        assertThat(scheduler.alarms[taskId]).isEqualTo(second)
        // Al sonar en las segundas 02:30, la entrega se reconoce como vigente.
        dates.millis = second.toEpochMilliseconds()
        assertThat(reminders.findDelivery(habitId, fold, second, "TEST")).isNotNull()
        assertThat(reminders.findDelivery(taskId, fold, second, "TEST")?.at).isEqualTo(second)
    }

    @Test
    fun `O-006 - antes de la hora repetida el aviso va a las primeras 02-30`() = runTest {
        val fold = LocalDate(2026, 10, 25)
        val dates = FakeDateProvider(fold)
        val (leer, repos) = seed(dates, LocalTime(2, 30))
        val first = Instant.parse("2026-10-25T00:30:00Z")
        dates.millis = Instant.parse("2026-10-25T00:00:00Z").toEpochMilliseconds() // las 02:00 de verano
        val reminders = reschedule(repos, dates, fold)
        reminders()
        assertThat(scheduler.alarms["habit|$leer|2026-10-25"]).isEqualTo(first)
        dates.millis = first.toEpochMilliseconds()
        assertThat(reminders.findDelivery("habit|$leer|2026-10-25", fold, first, "TEST")?.at).isEqualTo(first)
    }

    @Test
    fun `O-006 - a las 00-35Z, con la primera 02-30 en la gracia, se programa la segunda`() = runTest {
        // Revisión: la ventana empieza 10 min antes; la primera 02:30 (00:30Z) cae ahí y no debe tapar la segunda.
        val fold = LocalDate(2026, 10, 25)
        val dates = FakeDateProvider(fold)
        val (leer, repos) = seed(dates, LocalTime(2, 30))
        val second = Instant.parse("2026-10-25T01:30:00Z")
        dates.millis = Instant.parse("2026-10-25T00:35:00Z").toEpochMilliseconds()
        val reminders = reschedule(repos, dates, fold)
        val id = "habit|$leer|2026-10-25"
        assertThat(reminders().map { it.id }).contains(id)
        assertThat(scheduler.alarms[id]).isEqualTo(second)
        dates.millis = second.toEpochMilliseconds()
        assertThat(reminders.findDelivery(id, fold, second, "TEST")?.at).isEqualTo(second)
    }
}
