package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.domain.model.Task
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.review
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import org.junit.Test

// Alarmas fuertes (D-042): qué avisos suenan como alarma.
class AlarmRulesTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val profile = Profile("p", "Ana", startDate = NOV30, reviewTime = LocalTime(8, 0), birthDate = null)

    private fun timed(item: HabitWithSchedules, time: LocalTime, alarm: Boolean) =
        item.copy(habit = item.habit.copy(startTime = time, alarm = alarm))

    private fun input(habits: List<HabitWithSchedules>, tasks: List<Task> = emptyList()) = ReminderInput(
        profile,
        habits,
        emptyList(),
        emptyList(),
        (1..8).map { review(dec(it)) } + review(NOV30),
        ReminderSettings(plannedDates = (1..21).map { dec(it) }.toSet()),
        tasks,
    )

    private fun reminder(kind: ReminderKind, alarm: Boolean) =
        Reminder("x", Instant.fromEpochMilliseconds(0), kind, LocalDate(2026, 12, 9), LocalTime(7, 0), "X", alarm = alarm)

    @Test
    fun `el aviso de un habito con ALARMA suena como alarma y el resto como aviso`() {
        val loud = timed(habit("train"), LocalTime(7, 0), alarm = true)
        val quiet = timed(habit("read"), LocalTime(9, 0), alarm = false)
        val list = habitRemindersOn(dec(9), madrid, input(listOf(loud, quiet))).associateBy { it.habitId }
        assertThat(list.getValue("train").alarm).isTrue()
        assertThat(ringsAsAlarm(list.getValue("train"))).isTrue()
        assertThat(list.getValue("read").alarm).isFalse()
        assertThat(ringsAsAlarm(list.getValue("read"))).isFalse()
    }

    @Test
    fun `el aviso de una tarea con ALARMA lleva la marca`() {
        val task = Task("t", "Llamar", dec(9), dueDate = dec(9), dueTime = LocalTime(10, 0), alarm = true)
        val r = taskRemindersOn(dec(9), madrid, listOf(task)).single()
        assertThat(r.alarm).isTrue()
        assertThat(ringsAsAlarm(r)).isTrue()
    }

    @Test
    fun `la manana, la noche y el aviso de ya no se puede aplazar nunca son alarma`() {
        assertThat(ringsAsAlarm(reminder(ReminderKind.MORNING, alarm = true))).isFalse()
        assertThat(ringsAsAlarm(reminder(ReminderKind.EVENING, alarm = true))).isFalse()
        assertThat(ringsAsAlarm(reminder(ReminderKind.HABIT, alarm = true), snoozeRefused = true)).isFalse()
        assertThat(ringsAsAlarm(reminder(ReminderKind.TASK, alarm = false))).isFalse()
    }

    @Test
    fun `una tarea sin hora no guarda alarma`() {
        assertThat(taskAlarm(null, true)).isFalse()
        assertThat(taskAlarm(LocalTime(9, 0), true)).isTrue()
        assertThat(taskAlarm(LocalTime(9, 0), false)).isFalse()
    }

    @Test
    fun `la fila marca la alarma junto a su hora`() {
        assertThat(withAlarmLabel("07:00", alarm = true)).isEqualTo("07:00 · ALARMA")
        assertThat(withAlarmLabel("07:00", alarm = false)).isEqualTo("07:00")
        assertThat(withAlarmLabel(null, alarm = true)).isNull()
        assertThat(alertStyleOf(true)).isEqualTo(AlertStyle.ALARM)
        assertThat(ALARM_RING_MINUTES).isEqualTo(3)
    }

    @Test
    fun `un aviso mostrado deja de valer si su habito se registra o su tarea cambia de hora`() {
        val loud = timed(habit("train"), LocalTime(7, 0), alarm = true)
        val task = Task("t", "Llamar", dec(9), dueDate = dec(9), dueTime = LocalTime(10, 0), alarm = true)
        val shown = setOf("habit|train|2026-12-09", "task|t|2026-12-09", "habit|nadie|2026-12-09", "raro")
        val live = liveShownReminders(shown, madrid, input(listOf(loud), listOf(task)))
        assertThat(live).containsExactly("habit|train|2026-12-09", LocalTime(7, 0), "task|t|2026-12-09", LocalTime(10, 0))
        val moved = liveShownReminders(shown, madrid, input(listOf(loud), listOf(task.copy(dueTime = LocalTime(11, 0)))))
        assertThat(moved["task|t|2026-12-09"]).isEqualTo(LocalTime(11, 0))
        val logged = input(listOf(loud), emptyList()).copy(logs = listOf(com.isiteki.app.testing.logOf(loud, dec(9))))
        assertThat(liveShownReminders(shown, madrid, logged)).isEmpty()
        assertThat(ALARM_HARD_STOP_MINUTES).isGreaterThan(ALARM_RING_MINUTES)
    }

    @Test
    fun `O-015-17 - sin avisos puntuales la alarma caduca a los 3 min y con ellos el tope es de seguridad`() {
        assertThat(alarmTimeoutMinutes(canScheduleExact = false)).isEqualTo(ALARM_RING_MINUTES)
        assertThat(alarmTimeoutMinutes(canScheduleExact = true)).isEqualTo(ALARM_HARD_STOP_MINUTES)
    }
}
