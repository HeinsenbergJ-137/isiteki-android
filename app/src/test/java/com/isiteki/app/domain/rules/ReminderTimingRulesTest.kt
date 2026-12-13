package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.Test

// Tiempo de los avisos (D-029): +10 MIN, instante real de la alarma y entrega vigente.
class ReminderTimingRulesTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val train = timed(habit("train", minutes = 45), LocalTime(7, 0))
    private val read = habit("read")

    private fun timed(item: HabitWithSchedules, time: LocalTime?) = item.copy(habit = item.habit.copy(startTime = time))

    private fun at(date: LocalDate, hour: Int, minute: Int = 0, zone: TimeZone = madrid): Instant =
        LocalDateTime(date, LocalTime(hour, minute)).toInstant(zone)

    // ---- +10 MIN ----

    @Test
    fun `mover dias conserva la hora local aunque cambie el horario de verano`() {
        // 2027-03-28: Madrid pasa de UTC+1 a UTC+2.
        val before = at(LocalDate(2027, 3, 27), 7)
        val after = shiftDays(before, 1, madrid)
        assertThat(after.toLocalDateTime(madrid)).isEqualTo(LocalDateTime(LocalDate(2027, 3, 28), LocalTime(7, 0)))
        assertThat(shiftDays(before, 0, madrid)).isEqualTo(before)
    }

    @Test
    fun `mas 10 min suma a la hora del habito o a la actual si el aviso llego tarde y para en 23_50`() {
        assertThat(snoozedTime(LocalTime(7, 0), LocalTime(7, 2))).isEqualTo(LocalTime(7, 10))
        assertThat(snoozedTime(LocalTime(7, 0), LocalTime(7, 15))).isEqualTo(LocalTime(7, 25))
        assertThat(snoozedTime(LocalTime(23, 45), LocalTime(23, 45))).isEqualTo(LocalTime(23, 50))
        assertThat(snoozedTime(LocalTime(7, 55), LocalTime(7, 55))).isEqualTo(LocalTime(8, 5))
    }

    @Test
    fun `mas 10 min cerca de las 23_50 no mueve la hora hacia atras ni la repite`() {
        // Codex F6: a las 23:55 sobre un aviso de las 23:55 guardaba las 23:50.
        assertThat(snoozedTime(LocalTime(23, 55), LocalTime(23, 55))).isNull()
        assertThat(snoozedTime(LocalTime(23, 50), LocalTime(23, 50))).isNull()
        assertThat(snoozedTime(LocalTime(23, 55), LocalTime(23, 40))).isNull()
        assertThat(snoozePlan(timed(train, LocalTime(23, 55)), null, dec(9), LocalTime(23, 55))).isNull()
        assertThat(snoozeCheck(timed(train, LocalTime(23, 55)), null, logged = false, LocalTime(23, 55))).isEqualTo(SnoozeCheck.TOO_LATE)
        assertThat(canSnooze(LocalTime(23, 45))).isTrue()
        assertThat(canSnooze(LocalTime(23, 50))).isFalse()
    }

    @Test
    fun `mas 10 min solo vale para un habito pendiente con hora`() {
        val now = LocalTime(7, 0)
        assertThat(snoozeCheck(train, null, logged = false, now)).isEqualTo(SnoozeCheck.OK)
        assertThat(snoozeCheck(train, null, logged = true, now)).isEqualTo(SnoozeCheck.NOT_PENDING)
        assertThat(snoozeCheck(train, DayPlan("train", dec(9), skipped = true), logged = false, now)).isEqualTo(SnoozeCheck.NOT_PENDING)
        assertThat(snoozeCheck(read, null, logged = false, now)).isEqualTo(SnoozeCheck.NO_TIME)
    }

    @Test
    fun `mas 10 min guarda la hora nueva en el plan del dia sin tocar el resto`() {
        val plan = snoozePlan(train, null, dec(9), LocalTime(7, 0))!!
        assertThat(plan).isEqualTo(DayPlan("train", dec(9), startTime = LocalTime(7, 10)))
        val withMinutes = DayPlan("train", dec(9), startTime = LocalTime(18, 0), minutes = 30)
        assertThat(snoozePlan(train, withMinutes, dec(9), LocalTime(18, 1))).isEqualTo(withMinutes.copy(startTime = LocalTime(18, 10)))
        assertThat(snoozePlan(read, null, dec(9), LocalTime(7, 0))).isNull()
    }

    // ---- Instante real de la alarma ----

    /** 25 oct 2026: Madrid pasa de UTC+2 a UTC+1 a las 03:00; de 02:00 a 02:59 se repite. */
    private val fold = LocalDate(2026, 10, 25)
    private val secondQuarterPastTwo = Instant.parse("2026-10-25T01:15:00Z") // segundas 02:15 (UTC+1)

    @Test
    fun `en la hora repetida con fecha simulada la alarma va a la ocurrencia futura`() {
        // Codex F5: segundas 02:15 reales con un día simulado por delante; aviso de las 02:30 de «mañana».
        val real = realAlarmInstant(LocalDate(2026, 10, 26), LocalTime(2, 30), 1, madrid, secondQuarterPastTwo)
        assertThat(real).isEqualTo(Instant.parse("2026-10-25T01:30:00Z"))
        // La conversión antigua elegía las primeras 02:30, 45 min en el pasado.
        assertThat(shiftDays(at(LocalDate(2026, 10, 26), 2, 30), -1, madrid)).isLessThan(secondQuarterPastTwo)
    }

    @Test
    fun `si ninguna ocurrencia real es futura la alarma no se programa`() {
        val now = Instant.parse("2026-10-25T01:45:00Z") // segundas 02:45
        assertThat(realAlarmInstant(LocalDate(2026, 10, 26), LocalTime(2, 30), 1, madrid, now)).isNull()
        assertThat(realAlarmInstant(fold, LocalTime(2, 30), 0, madrid, now)).isNull()
    }

    @Test
    fun `la hora repetida tiene dos ocurrencias y la siguiente depende del momento`() {
        val first = Instant.parse("2026-10-25T00:30:00Z")
        val second = Instant.parse("2026-10-25T01:30:00Z")
        assertThat(occurrencesOf(fold, LocalTime(2, 30), madrid)).containsExactly(first, second).inOrder()
        assertThat(occurrencesOf(dec(9), LocalTime(7, 0), madrid)).containsExactly(at(dec(9), 7))
        assertThat(nextOccurrence(fold, LocalTime(2, 30), madrid, secondQuarterPastTwo)).isEqualTo(second)
        assertThat(nextOccurrence(fold, LocalTime(2, 30), madrid, Instant.parse("2026-10-25T00:00:00Z"))).isEqualTo(first)
        assertThat(nextOccurrence(fold, LocalTime(2, 30), madrid, second)).isNull()
    }

    @Test
    fun `antes de la hora repetida va a la primera ocurrencia y sin cambio de hora a la unica`() {
        val early = Instant.parse("2026-10-24T22:00:00Z")
        assertThat(realAlarmInstant(fold, LocalTime(2, 30), 0, madrid, early)).isEqualTo(Instant.parse("2026-10-25T00:30:00Z"))
        assertThat(realAlarmInstant(dec(20), LocalTime(7, 0), 11, madrid, at(dec(9), 6))).isEqualTo(at(dec(9), 7))
        // Hora que no existe (salto de primavera, 28 mar 2027 02:30): la que da la zona, 03:30.
        val gap = realAlarmInstant(LocalDate(2027, 3, 28), LocalTime(2, 30), 0, madrid, at(LocalDate(2027, 3, 27), 12))
        assertThat(gap?.toLocalDateTime(madrid)).isEqualTo(LocalDateTime(LocalDate(2027, 3, 28), LocalTime(3, 30)))
    }

    // ---- Entrega de una alarma ----

    private fun reminderAt(instant: Instant) =
        Reminder("habit|train|2026-12-09", instant, ReminderKind.HABIT, dec(9), LocalTime(9, 0), "Hábito train · 09:00")

    @Test
    fun `una alarma antigua no muestra el aviso movido`() {
        // Codex F4: la entrega de las 07:00 llega después de mover el hábito a las 09:00.
        val moved = reminderAt(at(dec(9), 9))
        assertThat(isCurrentDelivery(at(dec(9), 7), moved, at(dec(9), 7))).isFalse()
        assertThat(isCurrentDelivery(at(dec(9), 9), moved, at(dec(9), 9))).isTrue()
        assertThat(isCurrentDelivery(at(dec(9), 9), null, at(dec(9), 9))).isFalse()
    }

    @Test
    fun `una alarma de otro dia o fuera de la tolerancia no se muestra`() {
        val r = reminderAt(at(dec(9), 9))
        assertThat(isCurrentDelivery(r.at, r, r.at + 10.minutes)).isTrue()
        assertThat(isCurrentDelivery(r.at, r, r.at + 15.minutes)).isTrue()
        assertThat(isCurrentDelivery(r.at, r, r.at + 16.minutes)).isFalse()
        assertThat(isCurrentDelivery(r.at, r, at(dec(10), 9))).isFalse()
        assertThat(isCurrentDelivery(r.at, r, r.at - 2.minutes)).isFalse()
    }
}
