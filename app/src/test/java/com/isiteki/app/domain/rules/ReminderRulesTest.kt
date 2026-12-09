package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import com.isiteki.app.testing.review
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.Test

class ReminderRulesTest {
    private val madrid = TimeZone.of("Europe/Madrid")
    private val tokyo = TimeZone.of("Asia/Tokyo")
    private val profile = Profile("p", "Ana", startDate = NOV30, reviewTime = LocalTime(8, 0), birthDate = null)
    private val train = timed(habit("train", minutes = 45), LocalTime(7, 0))
    private val read = habit("read")

    private fun timed(item: HabitWithSchedules, time: LocalTime?) = item.copy(habit = item.habit.copy(startTime = time))

    private fun at(date: LocalDate, hour: Int, minute: Int = 0, zone: TimeZone = madrid): Instant =
        LocalDateTime(date, LocalTime(hour, minute)).toInstant(zone)

    /**
     * Todo al día para el 9: revisado hasta el 8 (un día revisado queda cerrado y no avisa) y todo
     * planificado, para aislar lo que se prueba.
     */
    private fun input(
        habits: List<HabitWithSchedules> = listOf(train, read),
        plans: List<DayPlan> = emptyList(),
        logs: List<com.isiteki.app.domain.model.HabitLog> = emptyList(),
        reviews: List<com.isiteki.app.domain.model.MorningReview> = (1..8).map { review(dec(it)) } + review(NOV30),
        settings: ReminderSettings = ReminderSettings(plannedDates = (1..21).map { dec(it) }.toSet()),
        profile: Profile? = this.profile,
    ) = ReminderInput(profile, habits, plans, logs, reviews, settings)

    private fun ids(list: List<Reminder>) = list.map { it.id }

    // ---- Hábitos ----

    @Test
    fun `un habito con hora suena a su hora con titulo y texto`() {
        val list = habitRemindersOn(dec(9), madrid, input())
        assertThat(list).hasSize(1)
        val r = list.single()
        assertThat(r.id).isEqualTo("habit|train|2026-12-09")
        assertThat(r.at).isEqualTo(at(dec(9), 7))
        assertThat(r.title).isEqualTo("Hábito train · 07:00")
        assertThat(r.text).isEqualTo("45 min. Empieza ahora.")
        assertThat(r.minutes).isEqualTo(45)
        assertThat(r.kind).isEqualTo(ReminderKind.HABIT)
        assertThat(r.target).isEqualTo(ReminderTarget.TODAY)
    }

    @Test
    fun `un habito ya registrado no suena`() {
        val list = habitRemindersOn(dec(9), madrid, input(logs = listOf(logOf(train, dec(9)))))
        assertThat(list).isEmpty()
    }

    @Test
    fun `un habito registrado otro dia si suena`() {
        val list = habitRemindersOn(dec(9), madrid, input(logs = listOf(logOf(train, dec(8)))))
        assertThat(ids(list)).containsExactly("habit|train|2026-12-09")
    }

    @Test
    fun `un habito quitado de hoy no suena`() {
        val plans = listOf(DayPlan("train", dec(9), skipped = true))
        assertThat(habitRemindersOn(dec(9), madrid, input(plans = plans))).isEmpty()
        assertThat(habitRemindersOn(dec(10), madrid, input(plans = plans))).hasSize(1)
    }

    @Test
    fun `el plan del dia cambia la hora y los minutos del aviso`() {
        val plans = listOf(DayPlan("train", dec(9), startTime = LocalTime(18, 30), minutes = 30))
        val r = habitRemindersOn(dec(9), madrid, input(plans = plans)).single()
        assertThat(r.at).isEqualTo(at(dec(9), 18, 30))
        assertThat(r.title).isEqualTo("Hábito train · 18:30")
        assertThat(r.text).isEqualTo("30 min. Empieza ahora.")
    }

    @Test
    fun `un dia sin hora no suena aunque el habito tenga hora y una hora solo de hoy si suena`() {
        val cleared = listOf(DayPlan("train", dec(9), clearTime = true))
        assertThat(habitRemindersOn(dec(9), madrid, input(plans = cleared))).isEmpty()
        val onlyToday = listOf(DayPlan("read", dec(9), startTime = LocalTime(22, 0)))
        assertThat(ids(habitRemindersOn(dec(9), madrid, input(plans = onlyToday))))
            .containsExactly("habit|train|2026-12-09", "habit|read|2026-12-09")
    }

    @Test
    fun `un habito que no toca ese dia o archivado no suena y un semanal activo si`() {
        val weekdays = timed(habit("work", days = com.isiteki.app.testing.WEEKDAYS), LocalTime(9, 0))
        val archived = timed(habit("old", archivedOn = dec(9)), LocalTime(9, 0))
        val weekly = timed(habit("call", timesPerWeek = 2), LocalTime(19, 0))
        val habits = listOf(weekdays, archived, weekly)
        // 2026-12-12 es sábado.
        assertThat(ids(habitRemindersOn(dec(12), madrid, input(habits = habits)))).containsExactly("habit|call|2026-12-12")
        assertThat(ids(habitRemindersOn(dec(9), madrid, input(habits = habits))))
            .containsExactly("habit|work|2026-12-09", "habit|call|2026-12-09")
    }

    @Test
    fun `con los avisos de habitos apagados no suena ninguno y coincide con el contador del plan`() {
        val off = input(settings = ReminderSettings(habitAlarms = false))
        assertThat(habitRemindersOn(dec(9), madrid, off)).isEmpty()
        val on = input()
        assertThat(habitRemindersOn(dec(9), madrid, on)).hasSize(habitAlarmCount(on.habits, on.plans, on.logs, dec(9), true))
    }

    @Test
    fun `un dia cerrado por la revision no avisa aunque el reloj retroceda`() {
        // Codex F3: la revisión del 9 se confirmó el 10 y el reloj vuelve al 9.
        val closed = input(reviews = (1..9).map { review(dec(it)) })
        assertThat(remindersOn(dec(9), madrid, closed)).isEmpty()
        assertThat(habitRemindersOn(dec(9), madrid, closed)).isEmpty()
        assertThat(upcomingReminders(at(dec(9), 6), madrid, closed).map { it.date }).doesNotContain(dec(9))
        assertThat(ids(habitRemindersOn(dec(10), madrid, closed))).containsExactly("habit|train|2026-12-10")
    }

    // ---- Ventana de 36 h ----

    @Test
    fun `la ventana cruza la medianoche y llega hasta 36 h despues`() {
        val late = timed(habit("late"), LocalTime(23, 30))
        val quiet = ReminderSettings(morning = false, evening = false)
        val list = upcomingReminders(at(dec(9), 23), madrid, input(habits = listOf(train, late), settings = quiet))
        assertThat(ids(list)).containsExactly(
            "habit|late|2026-12-09",
            "habit|train|2026-12-10",
            "habit|late|2026-12-10",
            "habit|train|2026-12-11",
        ).inOrder()
    }

    @Test
    fun `lo que ya paso no se programa y el limite de 36 h se incluye`() {
        val now = at(dec(9), 7)
        val list = upcomingReminders(now, madrid, input(settings = ReminderSettings(eveningTime = LocalTime(19, 0))))
        // 07:00 de hoy ya pasó (no se incluye el instante actual); 19:00 de mañana es justo el límite.
        assertThat(list.map { it.at }).doesNotContain(now)
        assertThat(ids(list)).contains("evening|2026-12-10")
        val after = upcomingReminders(now, madrid, input(settings = ReminderSettings(eveningTime = LocalTime(19, 1))))
        assertThat(ids(after)).doesNotContain("evening|2026-12-10")
    }

    @Test
    fun `los avisos salen ordenados por instante`() {
        val list = upcomingReminders(at(dec(9), 0), madrid, input(reviews = emptyList(), settings = ReminderSettings()))
        assertThat(list.map { it.at }).isInOrder()
        assertThat(list.first().id).isEqualTo("habit|train|2026-12-09")
    }

    @Test
    fun `sin perfil no hay avisos`() {
        assertThat(upcomingReminders(at(dec(9), 0), madrid, input(profile = null, reviews = emptyList()))).isEmpty()
    }

    // ---- Zona horaria y fecha simulada ----

    @Test
    fun `al cambiar de zona horaria el aviso sigue a la misma hora local`() {
        val inMadrid = habitRemindersOn(dec(9), madrid, input()).single()
        val inTokyo = habitRemindersOn(dec(9), tokyo, input()).single()
        assertThat(inMadrid.at).isNotEqualTo(inTokyo.at)
        assertThat(inTokyo.at.toLocalDateTime(tokyo)).isEqualTo(LocalDateTime(dec(9), LocalTime(7, 0)))
        assertThat(inTokyo.id).isEqualTo(inMadrid.id)
    }

    @Test
    fun `con fecha simulada los avisos son del dia simulado y se pasan al reloj real`() {
        // Reloj real: 9 dic 06:00. Fecha simulada: +11 días (20 dic).
        val simulatedNow = shiftDays(at(dec(9), 6), 11, madrid)
        assertThat(simulatedNow).isEqualTo(at(dec(20), 6))
        val next = upcomingReminders(simulatedNow, madrid, input()).first()
        assertThat(next.id).isEqualTo("habit|train|2026-12-20")
        assertThat(shiftDays(next.at, -11, madrid)).isEqualTo(at(dec(9), 7))
    }

    @Test
    fun `mover dias conserva la hora local aunque cambie el horario de verano`() {
        // 2027-03-28: Madrid pasa de UTC+1 a UTC+2.
        val before = at(LocalDate(2027, 3, 27), 7)
        val after = shiftDays(before, 1, madrid)
        assertThat(after.toLocalDateTime(madrid)).isEqualTo(LocalDateTime(LocalDate(2027, 3, 28), LocalTime(7, 0)))
        assertThat(shiftDays(before, 0, madrid)).isEqualTo(before)
    }

    // ---- Mañana ----

    @Test
    fun `la manana no suena con la revision de ayer hecha y el dia planificado`() {
        assertThat(morningReminderOn(dec(9), madrid, input())).isNull()
    }

    @Test
    fun `la manana suena si falta la revision de ayer y abre la revision`() {
        val r = morningReminderOn(dec(9), madrid, input(reviews = listOf(review(dec(7)))))!!
        assertThat(r.id).isEqualTo("morning|2026-12-09")
        assertThat(r.at).isEqualTo(at(dec(9), 8))
        assertThat(r.title).isEqualTo("Revisión de ayer y plan de hoy · 1 min")
        assertThat(r.target).isEqualTo(ReminderTarget.REVIEW)
    }

    @Test
    fun `la manana suena si solo falta el plan de hoy y abre el plan`() {
        val r = morningReminderOn(dec(9), madrid, input(settings = ReminderSettings(plannedDates = setOf(dec(10)))))!!
        assertThat(r.target).isEqualTo(ReminderTarget.PLAN)
    }

    @Test
    fun `la manana del primer dia no pide revision y sin habitos no pide plan`() {
        val newProfile = profile.copy(startDate = dec(9))
        assertThat(morningReminderOn(dec(9), madrid, input(profile = newProfile, reviews = emptyList()))).isNull()
        assertThat(morningReminderOn(dec(9), madrid, input(habits = emptyList(), settings = ReminderSettings()))).isNull()
    }

    @Test
    fun `con el aviso de la manana apagado no suena`() {
        val off = input(reviews = emptyList(), settings = ReminderSettings(morning = false))
        assertThat(morningReminderOn(dec(9), madrid, off)).isNull()
    }

    // ---- Noche ----

    @Test
    fun `la noche no suena si hoy ya hay algo cumplido`() {
        assertThat(eveningReminderOn(dec(9), madrid, input(logs = listOf(logOf(read, dec(9)))))).isNull()
    }

    @Test
    fun `la noche suena si hoy no hay nada cumplido con el texto del modo`() {
        val hard = eveningReminderOn(dec(9), madrid, input(logs = listOf(logOf(read, dec(8)))))!!
        assertThat(hard.title).isEqualTo("Hoy aún no cuenta.")
        assertThat(hard.at).isEqualTo(at(dec(9), 21))
        assertThat(hard.target).isEqualTo(ReminderTarget.TODAY)
        val normal = eveningReminderOn(dec(9), madrid, input(settings = ReminderSettings(hardMode = false)))!!
        assertThat(normal.title).isEqualTo(ONE_HABIT_IS_ENOUGH)
    }

    @Test
    fun `la noche no suena si apagada o si ese dia no toca ningun habito`() {
        assertThat(eveningReminderOn(dec(9), madrid, input(settings = ReminderSettings(evening = false)))).isNull()
        assertThat(eveningReminderOn(dec(9), madrid, input(habits = listOf(habit("late", createdOn = dec(10)))))).isNull()
    }

    @Test
    fun `la noche calla si el objetivo semanal exigible ya se cumplio`() {
        // Codex F9: 3 por semana creado el sábado 12 (exige 1); hecho el sábado; domingo 13 sin nada.
        val weekly = habit("call", createdOn = dec(12), timesPerWeek = 3)
        val done = input(habits = listOf(weekly), logs = listOf(logOf(weekly, dec(12))))
        assertThat(eveningReminderOn(dec(13), madrid, done)).isNull()
        // Sin cumplir el objetivo exigible, sí suena.
        assertThat(eveningReminderOn(dec(13), madrid, input(habits = listOf(weekly)))).isNotNull()
    }

    @Test
    fun `la noche suena por un fijo de hoy sin marcar aunque el semanal este cumplido`() {
        val weekly = habit("call", createdOn = dec(12), timesPerWeek = 3)
        val fixed = habit("work", days = setOf(kotlinx.datetime.DayOfWeek.SUNDAY))
        val logs = listOf(logOf(weekly, dec(12)))
        assertThat(eveningReminderOn(dec(13), madrid, input(habits = listOf(weekly, fixed), logs = logs))).isNotNull()
        assertThat(hasPendingCommitment(dec(13), listOf(weekly, fixed), logs)).isTrue()
        assertThat(hasPendingCommitment(dec(13), listOf(weekly), logs)).isFalse()
        // Quitado de hoy sigue exigido: el plan no cambia el compromiso.
        assertThat(hasPendingCommitment(dec(13), listOf(fixed), emptyList())).isTrue()
    }

    @Test
    fun `con todo apagado no hay ningun aviso`() {
        val off = ReminderSettings(habitAlarms = false, morning = false, evening = false)
        assertThat(upcomingReminders(at(dec(9), 0), madrid, input(reviews = emptyList(), settings = off))).isEmpty()
    }

    // ---- Textos y +10 MIN ----

    @Test
    fun `textos de la notificacion`() {
        assertThat(habitReminderTitle("Entrenar", LocalTime(7, 5))).isEqualTo("Entrenar · 07:05")
        assertThat(habitReminderText(90)).isEqualTo("1 h 30 min. Empieza ahora.")
        assertThat(habitDoneText(45)).isEqualTo("Hecho. +45 min")
        assertThat(eveningReminderText(true)).isEqualTo(TODAY_NOT_COUNTING_YET)
        assertThat(eveningReminderText(false)).isEqualTo(ONE_HABIT_IS_ENOUGH)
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
}
