package com.isiteki.app.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.repository.SetupResult
import com.isiteki.app.domain.repository.SnoozeResult
import com.isiteki.app.domain.rules.EVERY_DAY
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.SnoozeCheck
import com.isiteki.app.domain.rules.habitDoneConfirmation
import com.isiteki.app.testing.FakeDatabase
import com.isiteki.app.testing.FakeDateProvider
import com.isiteki.app.testing.FakeReminderScheduler
import com.isiteki.app.testing.FakeSettings
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.onboardingInput
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Test

// Programación de las alarmas con un planificador falso (D-029). Hoy = miércoles 2026-12-09, Madrid.
// Perfil creado hoy con revisión a las 07:30, «Entrenar» sin hora y «Leer» a las 07:00.
class RescheduleRemindersTest {
    private val zone = TimeZone.of("Europe/Madrid")
    private val db = FakeDatabase()
    private val dates = FakeDateProvider(dec(9))
    private val repos = db.repositories(dates)
    private val settings = FakeSettings(LocalSettings(plannedDates = setOf(dec(9))))
    private val scheduler = FakeReminderScheduler()
    private var offset = 0
    private val reschedule = RescheduleReminders(repos.journal, repos.plan, repos.task, settings, dates, scheduler, { zone }, { offset })
    private val actions = ReminderActions(repos.plan, repos.log, repos.task, reschedule) { zone }

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Instant = LocalDateTime(date, LocalTime(hour, minute)).toInstant(zone)

    private fun setNow(instant: Instant) {
        dates.millis = instant.toEpochMilliseconds() - 1
    }

    /** Devuelve el id de «Leer». */
    private suspend fun setUp(): String {
        assertThat(repos.profile.completeOnboarding(onboardingInput())).isInstanceOf(SetupResult.Ok::class.java)
        repos.habit.create(HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 30, EVERY_DAY, startTime = LocalTime(7, 0)))
        setNow(at(dec(9), 6))
        return repos.habit.observeHabits().first().first { it.habit.title == "Leer" }.habit.id
    }

    @Test
    fun `programa los avisos de las proximas 36 h a su hora y guarda sus ids`() = runTest {
        val leer = setUp()
        val list = reschedule()
        val expected = listOf("habit|$leer|2026-12-09", "evening|2026-12-09", "habit|$leer|2026-12-10", "morning|2026-12-10")
        assertThat(list.map { it.id }).containsExactlyElementsIn(expected).inOrder()
        assertThat(scheduler.alarms["habit|$leer|2026-12-09"]).isEqualTo(at(dec(9), 7))
        assertThat(scheduler.alarms["morning|2026-12-10"]).isEqualTo(at(dec(10), 7, 30))
        assertThat(scheduler.ids).containsExactlyElementsIn(expected)
        assertThat(scheduler.refreshAt).isEqualTo(at(dec(9), 18))
    }

    @Test
    fun `cancela las alarmas que ya no tocan tambien las del otro modo`() = runTest {
        val leer = setUp()
        scheduler.ids = setOf("habit|otro|2026-12-09", "habit|$leer|2026-12-09")
        reschedule()
        assertThat(scheduler.cancelled).containsExactly("habit|otro|2026-12-09")
        assertThat(scheduler.ids).doesNotContain("habit|otro|2026-12-09")
    }

    @Test
    fun `registrar el habito cancela su aviso y el de la noche`() = runTest {
        val leer = setUp()
        reschedule()
        scheduler.clearCalls()
        assertThat(repos.log.setDone(leer, dec(9), done = true)).isEqualTo(LogResult.Ok)
        reschedule()
        assertThat(scheduler.cancelled).containsExactly("habit|$leer|2026-12-09", "evening|2026-12-09")
        assertThat(scheduler.alarms.keys).containsExactly("habit|$leer|2026-12-10", "morning|2026-12-10")
    }

    @Test
    fun `un aviso que acaba de pasar no se cancela ni se vuelve a programar`() = runTest {
        val leer = setUp()
        reschedule()
        scheduler.clearCalls()
        setNow(at(dec(9), 7, 5))
        reschedule()
        assertThat(scheduler.cancelled).isEmpty()
        assertThat(scheduler.scheduledCalls).doesNotContain("habit|$leer|2026-12-09")
        assertThat(scheduler.ids).contains("habit|$leer|2026-12-09")
        // Pasada la gracia, se olvida.
        setNow(at(dec(9), 7, 11))
        reschedule()
        assertThat(scheduler.ids).doesNotContain("habit|$leer|2026-12-09")
    }

    @Test
    fun `con fecha simulada calcula el dia simulado y programa en el reloj real`() = runTest {
        val leer = setUp()
        offset = 11
        setNow(at(dec(20), 6))
        val list = reschedule()
        assertThat(list.first().id).isEqualTo("habit|$leer|2026-12-20")
        assertThat(scheduler.alarms["habit|$leer|2026-12-20"]).isEqualTo(at(dec(9), 7))
        assertThat(scheduler.refreshAt).isEqualTo(at(dec(9), 18))
    }

    @Test
    fun `con todos los avisos apagados cancela todo y no programa nada`() = runTest {
        setUp()
        reschedule()
        val before = scheduler.ids
        settings.value.value = settings.value.value.copy(habitAlarmsEnabled = false, morningReminder = false, eveningReminder = false)
        assertThat(reschedule()).isEmpty()
        assertThat(scheduler.cancelled).containsExactlyElementsIn(before)
        assertThat(scheduler.alarms).isEmpty()
        assertThat(scheduler.ids).isEmpty()
    }

    @Test
    fun `al sonar se comprueba que el aviso sigue vigente`() = runTest {
        val leer = setUp()
        assertThat(reschedule.find("habit|$leer|2026-12-09", dec(9))?.title).isEqualTo("Leer · 07:00")
        repos.log.setDone(leer, dec(9), done = true)
        assertThat(reschedule.find("habit|$leer|2026-12-09", dec(9))).isNull()
        assertThat(reschedule.find("habit|otro|2026-12-09", dec(9))).isNull()
    }

    @Test
    fun `los cambios de datos llegan por inputs`() = runTest {
        val leer = setUp()
        repos.plan.save(DayPlan(leer, dec(9), skipped = true))
        assertThat(reschedule.apply(reschedule.inputs().first()).map { it.id }).doesNotContain("habit|$leer|2026-12-09")
    }

    // ---- Botones de la notificación ----

    @Test
    fun `HECHO registra con los minutos del dia y cancela el aviso`() = runTest {
        val leer = setUp()
        repos.plan.save(DayPlan(leer, dec(9), minutes = 45))
        reschedule()
        assertThat(actions.done(leer, dec(9))).isEqualTo(DoneResult.Created(45))
        assertThat(db.activeLogs().single().minutes).isEqualTo(45)
        assertThat(scheduler.cancelled).contains("habit|$leer|2026-12-09")
    }

    @Test
    fun `HECHO confirma los minutos congelados y no repite la ganancia`() = runTest {
        // Codex F10: el aviso llegó con 30 min, el plan pasa a 45 y después se toca HECHO.
        val leer = setUp()
        repos.plan.save(DayPlan(leer, dec(9), minutes = 30))
        val shown = reschedule.find("habit|$leer|2026-12-09", dec(9))!!
        assertThat(shown.minutes).isEqualTo(30)
        repos.plan.save(DayPlan(leer, dec(9), minutes = 45))
        val first = actions.done(leer, dec(9))
        assertThat(first).isEqualTo(DoneResult.Created(45))
        assertThat(habitDoneConfirmation((first as DoneResult.Created).minutes)).isEqualTo("Hecho. +45 min")
        // Ya marcado desde Hoy u otro aviso: no anuncia otra ganancia.
        assertThat(actions.done(leer, dec(9))).isEqualTo(DoneResult.AlreadyDone)
        assertThat(habitDoneConfirmation(null)).isEqualTo("Ya registrado.")
        assertThat(db.activeLogs()).hasSize(1)
    }

    @Test
    fun `MAS 10 MIN mueve la hora en el plan de hoy y reprograma`() = runTest {
        val leer = setUp()
        setNow(at(dec(9), 7, 1))
        assertThat(actions.snooze(leer, dec(9))).isEqualTo(SnoozeResult.Ok(LocalTime(7, 10)))
        assertThat(repos.plan.observePlans().first()).containsExactly(DayPlan(leer, dec(9), startTime = LocalTime(7, 10)))
        assertThat(scheduler.alarms["habit|$leer|2026-12-09"]).isEqualTo(at(dec(9), 7, 10))
    }

    @Test
    fun `MAS 10 MIN no hace nada si el habito no tiene hora o no existe`() = runTest {
        setUp()
        val train = repos.habit.observeHabits().first().first { it.habit.title == "Entrenar" }.habit.id
        assertThat(actions.snooze(train, dec(9))).isEqualTo(SnoozeResult.Refused(SnoozeCheck.NO_TIME))
        assertThat(actions.snooze("nope", dec(9))).isEqualTo(SnoozeResult.UnknownHabit)
        assertThat(repos.plan.observePlans().first()).isEmpty()
    }

    @Test
    fun `MAS 10 MIN a las 23_55 no adelanta la hora y conserva el aviso`() = runTest {
        // Codex F6: aviso de las 23:55 tocado a las 23:55.
        val leer = setUp()
        repos.plan.save(DayPlan(leer, dec(9), startTime = LocalTime(23, 55)))
        setNow(at(dec(9), 23, 55))
        assertThat(actions.snooze(leer, dec(9))).isEqualTo(SnoozeResult.Refused(SnoozeCheck.TOO_LATE))
        assertThat(repos.plan.observePlans().first()).containsExactly(DayPlan(leer, dec(9), startTime = LocalTime(23, 55)))
        assertThat(reschedule.find("habit|$leer|2026-12-09", dec(9))).isNotNull()
    }

    @Test
    fun `MAS 10 MIN solo cambia la hora y conserva los minutos guardados despues del aviso`() = runTest {
        // Codex F7: el aviso llegó con 30 min; el usuario guarda 45 y después toca +10 MIN.
        val leer = setUp()
        repos.plan.save(DayPlan(leer, dec(9), minutes = 30))
        repos.plan.save(DayPlan(leer, dec(9), minutes = 45))
        setNow(at(dec(9), 7, 1))
        assertThat(actions.snooze(leer, dec(9))).isEqualTo(SnoozeResult.Ok(LocalTime(7, 10)))
        assertThat(repos.plan.observePlans().first()).containsExactly(DayPlan(leer, dec(9), startTime = LocalTime(7, 10), minutes = 45))
        // Ya registrado, no se mueve nada.
        repos.log.setDone(leer, dec(9), done = true)
        assertThat(actions.snooze(leer, dec(9))).isEqualTo(SnoozeResult.Refused(SnoozeCheck.NOT_PENDING))
    }

    @Test
    fun `el refresco queda a 12 h aunque no haya avisos`() = runTest {
        setUp()
        settings.value.value = settings.value.value.copy(habitAlarmsEnabled = false, morningReminder = false, eveningReminder = false)
        reschedule()
        assertThat(scheduler.refreshAt).isEqualTo(at(dec(9), 6) + 12.hours)
    }
}
