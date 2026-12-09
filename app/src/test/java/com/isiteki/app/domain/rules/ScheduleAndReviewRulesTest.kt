package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.testing.EVERY_DAY
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.WEEKDAYS
import com.isiteki.app.testing.daysOfWeek
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.reschedule
import com.isiteki.app.testing.review
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.junit.Test

class ScheduleAndReviewRulesTest {

    // ---- Programación versionada ----

    @Test
    fun `no esta programado antes del alta`() {
        val h = habit(createdOn = dec(3))
        assertThat(isScheduled(h, dec(2))).isFalse()
        assertThat(isScheduled(h, dec(3))).isTrue()
    }

    @Test
    fun `respeta los dias de la version vigente`() {
        val h = habit(days = WEEKDAYS)
        assertThat(isScheduled(h, dec(4))).isTrue() // viernes
        assertThat(isScheduled(h, dec(5))).isFalse() // sábado
    }

    @Test
    fun `la version vigente es la ultima con fecha efectiva anterior o igual`() {
        val h = habit()
        val schedules = reschedule(h.schedules, "h1", setOf(DayOfWeek.MONDAY), from = dec(7))
        assertThat(scheduleOn(schedules, dec(6))!!.daysOfWeek).isEqualTo(EVERY_DAY)
        assertThat(scheduleOn(schedules, dec(7))!!.daysOfWeek).containsExactly(DayOfWeek.MONDAY)
        assertThat(scheduleOn(schedules, NOV30.previousDay())).isNull()
    }

    @Test
    fun `reprogramar dos veces el mismo dia sustituye la version de ese dia y conserva las anteriores`() {
        val h = habit()
        val first = reschedule(h.schedules, "h1", setOf(DayOfWeek.MONDAY), from = dec(7))
        val second = reschedule(first, "h1", setOf(DayOfWeek.TUESDAY), from = dec(7))
        assertThat(second).hasSize(2)
        assertThat(second.single { it.effectiveFrom == dec(7) }.daysOfWeek).containsExactly(DayOfWeek.TUESDAY)
        assertThat(second.single { it.effectiveFrom == NOV30 }.daysOfWeek).isEqualTo(EVERY_DAY)
    }

    @Test
    fun `reprogramar el dia del alta sustituye la version inicial`() {
        val h = habit(createdOn = dec(7))
        val result = reschedule(h.schedules, "h1", WEEKDAYS, from = dec(7))
        assertThat(result).hasSize(1)
        assertThat(result.single().daysOfWeek).isEqualTo(WEEKDAYS)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `no se puede reprogramar sin dias`() {
        reschedule(emptyList(), "h1", emptySet(), from = dec(7))
    }

    @Test
    fun `scheduledOn ordena por sortOrder`() {
        val a = habit(id = "a").let { it.copy(habit = it.habit.copy(sortOrder = 2)) }
        val b = habit(id = "b").let { it.copy(habit = it.habit.copy(sortOrder = 1)) }
        val c = habit(id = "c", archivedOn = dec(7))
        assertThat(scheduledOn(listOf(a, b, c), dec(7)).map { it.habit.id }).containsExactly("b", "a").inOrder()
    }

    // ---- Ventana y revisión ----

    @Test
    fun `ventana de 2 dias calendario`() {
        assertThat(isWithinEditWindow(dec(7), today = dec(7))).isTrue()
        assertThat(isWithinEditWindow(dec(6), today = dec(7))).isTrue()
        assertThat(isWithinEditWindow(dec(5), today = dec(7))).isFalse()
        assertThat(isWithinEditWindow(dec(8), today = dec(7))).isFalse()
    }

    @Test
    fun `ventana que cruza de mes y de año`() {
        val jan1 = kotlinx.datetime.LocalDate(2027, 1, 1)
        assertThat(isWithinEditWindow(dec(31), today = jan1)).isTrue()
        assertThat(isWithinEditWindow(dec(30), today = jan1)).isFalse()
    }

    @Test
    fun `revision no aplica antes del alta ni para hoy`() {
        assertThat(reviewAvailability(dec(6), today = dec(7), profileStart = dec(7), alreadyReviewed = false))
            .isEqualTo(ReviewAvailability.NOT_APPLICABLE)
        assertThat(reviewAvailability(dec(7), today = dec(7), profileStart = NOV30, alreadyReviewed = false))
            .isEqualTo(ReviewAvailability.NOT_APPLICABLE)
    }

    @Test
    fun `revision ya hecha`() {
        assertThat(reviewAvailability(dec(6), today = dec(7), profileStart = NOV30, alreadyReviewed = true))
            .isEqualTo(ReviewAvailability.ALREADY_DONE)
    }

    @Test
    fun `momento memorable en una linea`() {
        assertThat(normalizeMoment("  Cena con\n  amigos  ")).isEqualTo("Cena con amigos")
        assertThat(normalizeMoment("   ")).isNull()
        assertThat(normalizeMoment(null)).isNull()
        assertThat(normalizeMoment("x".repeat(200))).hasLength(MEMORABLE_MOMENT_MAX)
    }

    @Test
    fun `horas de sueno acotadas a media hora`() {
        assertThat(normalizeSleepHours(7.3f)).isEqualTo(7.5f)
        assertThat(normalizeSleepHours(7.2f)).isEqualTo(7f)
        assertThat(normalizeSleepHours(30f)).isEqualTo(SLEEP_HOURS_MAX)
        assertThat(normalizeSleepHours(-1f)).isEqualTo(0f)
        assertThat(normalizeSleepHours(null)).isNull()
    }

    @Test
    fun `el sueno se dibuja en el dia en que uno se despierta`() {
        val map = sleepByWakeDate(listOf(review(dec(6), sleep = 7f), review(dec(7))))
        assertThat(map).containsExactly(dec(7), 7f)
    }

    @Test
    fun `correcciones relativas a lo que el usuario vio`() {
        val changes = reviewCorrections(initiallyDone = setOf("a", "b"), desiredDone = setOf("b", "c"))
        assertThat(changes.toAdd).containsExactly("c")
        assertThat(changes.toRemove).containsExactly("a")
        // Sin tocar nada no hay correcciones, aunque la base de datos haya cambiado mientras tanto.
        assertThat(reviewCorrections(setOf("a"), setOf("a"))).isEqualTo(ReviewChanges(emptySet(), emptySet()))
    }

    // ---- Onboarding ----

    private val validInput = OnboardingInput(
        name = "Neo",
        reviewTime = LocalTime(7, 30),
        mainHabit = CustomHabitInput("Entrenar 20 min", Area.BODY, HabitType.NON_NEGOTIABLE),
        templateKeys = setOf("mind_plan_day", "mind_no_screens"),
    )

    @Test
    fun `onboarding valido crea el habito propio y las plantillas`() {
        assertThat(validateOnboarding(validInput)).isEmpty()
        val habits = habitsToCreate(validInput)
        assertThat(habits.map { it.title }).containsExactly(
            "Entrenar 20 min",
            "Planificar el día",
            "Pantallas después de las 23:00",
        ).inOrder()
        assertThat(habits.first().templateKey).isNull()
    }

    @Test
    fun `onboarding exige nombre y un habito propio`() {
        val errors = validateOnboarding(validInput.copy(name = " ", mainHabit = validInput.mainHabit.copy(title = "")))
        assertThat(errors).containsExactly(OnboardingError.NAME_EMPTY, OnboardingError.HABIT_EMPTY)
    }

    @Test
    fun `onboarding limita a 5 habitos y sin titulos repetidos`() {
        val all = HabitTemplates.map { it.key }.toSet()
        assertThat(validateOnboarding(validInput.copy(templateKeys = all)))
            .contains(OnboardingError.TOO_MANY_HABITS)
        val dup = validInput.copy(mainHabit = validInput.mainHabit.copy(title = "leer 20 MIN"), templateKeys = setOf("mind_read"))
        assertThat(validateOnboarding(dup)).contains(OnboardingError.DUPLICATE_TITLE)
        assertThat(validateOnboarding(validInput.copy(templateKeys = setOf("nope"))))
            .contains(OnboardingError.UNKNOWN_TEMPLATE)
    }

    @Test
    fun `el catalogo incluye habitos accionables de Mente`() {
        val mind = HabitTemplates.filter { it.area == Area.MIND }
        assertThat(mind.map { it.type }).containsAtLeast(HabitType.NON_NEGOTIABLE, HabitType.AVOID)
        assertThat(HabitTemplates.map { it.key }.toSet()).hasSize(HabitTemplates.size)
    }

    // ---- Ids ----

    @Test
    fun `ids de registro deterministas y version 5`() {
        val a = logId("h1", dec(7))
        assertThat(logId("h1", dec(7))).isEqualTo(a)
        assertThat(logId("h1", dec(8))).isNotEqualTo(a)
        assertThat(java.util.UUID.fromString(a).version()).isEqualTo(5)
        assertThat(reviewId("p", dec(7))).isNotEqualTo(logId("p", dec(7)))
        assertThat(java.util.UUID.fromString(randomId()).version()).isEqualTo(4)
    }

    // ---- Cierre por revisión y cambios de hábito ----

    @Test
    fun `los cambios de habito empiezan tras el ultimo dia cerrado`() {
        assertThat(firstEditableDate(today = dec(7), lastReviewedDate = null)).isEqualTo(dec(7))
        assertThat(firstEditableDate(today = dec(7), lastReviewedDate = dec(6))).isEqualTo(dec(7))
        // Reloj que retrocede a un día ya cerrado (o anterior): el cambio empieza tras el cierre.
        assertThat(firstEditableDate(today = dec(7), lastReviewedDate = dec(7))).isEqualTo(dec(8))
        assertThat(firstEditableDate(today = dec(6), lastReviewedDate = dec(7))).isEqualTo(dec(8))
    }

    // ---- Ventana de revisión con horario de verano ----

    private val madrid = TimeZone.of("Europe/Madrid")

    private fun localDateAfter(day: LocalDate, elapsed: Duration): LocalDate =
        day.atStartOfDayIn(madrid).plus(elapsed).toLocalDateTime(madrid).date

    @Test
    fun `la ventana se mide en dias calendario aunque cambie la hora - primavera`() {
        // 2027-03-28: los relojes saltan de 02:00 a 03:00. De D (27) a las 00:00 de D+2 hay 47 h.
        val d = LocalDate(2027, 3, 27)
        assertThat(isWithinEditWindow(d, localDateAfter(d, 47.hours - 1.seconds))).isTrue()
        assertThat(localDateAfter(d, 47.hours)).isEqualTo(LocalDate(2027, 3, 29))
        assertThat(isWithinEditWindow(d, localDateAfter(d, 47.hours))).isFalse()
    }

    @Test
    fun `la ventana se mide en dias calendario aunque cambie la hora - otono`() {
        // 2027-10-31: los relojes vuelven de 03:00 a 02:00. De D (30) a las 00:00 de D+2 hay 49 h.
        val d = LocalDate(2027, 10, 30)
        assertThat(isWithinEditWindow(d, localDateAfter(d, 48.hours))).isTrue() // D+1, 23:00
        assertThat(isWithinEditWindow(d, localDateAfter(d, 49.hours - 1.seconds))).isTrue()
        assertThat(isWithinEditWindow(d, localDateAfter(d, 49.hours))).isFalse()
    }
}
