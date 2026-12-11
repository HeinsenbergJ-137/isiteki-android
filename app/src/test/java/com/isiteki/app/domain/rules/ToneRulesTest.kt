package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.Test

/** Tabla de tono de la Fase 8, §5 (D-036), y palabras que el sistema no dice nunca. */
class ToneRulesTest {

    private val week = LifeWeek(1_534, 4_160)
    private val nextWeek = LifeWeek(1_535, 4_160)

    @Test
    fun `el sereno manda sobre duro y normal`() {
        assertThat(toneFor(hardMode = true, serene = false)).isEqualTo(Tone.HARD)
        assertThat(toneFor(hardMode = false, serene = false)).isEqualTo(Tone.NORMAL)
        assertThat(toneFor(hardMode = true, serene = true)).isEqualTo(Tone.SERENE)
        assertThat(toneFor(hardMode = false, serene = true)).isEqualTo(Tone.SERENE)
    }

    @Test
    fun `aviso de la manana`() {
        assertThat(morningReminderText(Tone.HARD, week)).isEqualTo("Semana 1.534 de 4.160. Esta no vuelve. Revisión y plan · 1 min.")
        assertThat(morningReminderText(Tone.HARD, null)).isEqualTo("Esta semana no vuelve. Revisión y plan · 1 min.")
        assertThat(morningReminderText(Tone.NORMAL, week)).isEqualTo("Revisión de ayer y plan de hoy · 1 min.")
        assertThat(morningReminderText(Tone.SERENE, week)).isEqualTo("Cuando quieras: revisión y plan · 1 min.")
    }

    @Test
    fun `aviso de la noche`() {
        assertThat(eveningReminderText(Tone.HARD, 12, "Leer")).isEqualTo("Hoy aún no cuenta. Un hábito salva la racha de 12.")
        assertThat(eveningReminderText(Tone.NORMAL, 12, "Leer")).isEqualTo("Un hábito basta para que hoy cuente.")
        assertThat(eveningReminderText(Tone.SERENE, 12, "Planificar el día"))
            .isEqualTo("Si te apetece, uno pequeño basta: «Planificar el día».")
        assertThat(eveningReminderText(Tone.SERENE, 0, null)).isEqualTo("Si te apetece, uno pequeño basta.")
        assertThat(eveningReminderText(Tone.HARD, 0, "Leer")).isEqualTo("Un hábito y empiezas una racha nueva.")
        assertThat(eveningReminderText(Tone.NORMAL, 0, "Leer")).isEqualTo("Un hábito y empiezas una racha nueva.")
    }

    @Test
    fun `tras la revision si ayer conto es igual en los tres tonos`() {
        val facts = AfterReview(reviewedMinutes = 130, record = 23, newWeekAfterGray = false, lifeWeek = week)
        Tone.entries.forEach { assertThat(afterReviewLine(it, facts)).isEqualTo("Ayer contó. +2 h 10 min.") }
    }

    @Test
    fun `tras la revision si ayer no conto`() {
        val facts = AfterReview(reviewedMinutes = 0, record = 23, newWeekAfterGray = false, lifeWeek = week)
        assertThat(afterReviewLine(Tone.HARD, facts)).isEqualTo("Ayer no contó. Tu récord sigue en 23. Hoy, uno.")
        assertThat(afterReviewLine(Tone.NORMAL, facts)).isEqualTo("Ayer no contó. Tu récord sigue en 23. Hoy, uno.")
        assertThat(afterReviewLine(Tone.SERENE, facts)).isEqualTo("Ayer fue ayer. Hoy, uno pequeño.")
        assertThat(afterReviewLine(Tone.HARD, facts.copy(record = 0))).isEqualTo("Ayer no contó. Hoy, uno.")
    }

    @Test
    fun `lunes tras una semana que no conto`() {
        val facts = AfterReview(reviewedMinutes = 45, record = 23, newWeekAfterGray = true, lifeWeek = nextWeek)
        assertThat(afterReviewLine(Tone.HARD, facts)).isEqualTo("Semana gris. Empieza la 1.535.")
        assertThat(afterReviewLine(Tone.NORMAL, facts)).isEqualTo("Semana nueva. Empieza la 1.535.")
        assertThat(afterReviewLine(Tone.SERENE, facts)).isEqualTo("Semana nueva. Sin prisa.")
        assertThat(afterReviewLine(Tone.HARD, facts.copy(lifeWeek = null))).isEqualTo("Semana gris. Empieza otra.")
        assertThat(afterReviewLine(Tone.NORMAL, facts.copy(lifeWeek = null))).isEqualTo("Semana nueva. Empieza otra.")
    }

    @Test
    fun `datos tras la revision del lunes con la semana gris`() {
        val profile = Profile("p", "Ana", NOV30, LocalTime(8, 0), birthDate = LocalDate(1997, 1, 6))
        val daily = habit("h", createdOn = NOV30, area = Area.MIND)
        // Semana del 30 de noviembre: solo el lunes y el domingo (2 de 7, no cuenta).
        val logs = listOf(logOf(daily, NOV30), logOf(daily, dec(6)))
        val facts = afterReview(profile, listOf(daily), logs, reviewed = dec(6), today = dec(7), record = 1)
        assertThat(facts).isEqualTo(AfterReview(30, 1, newWeekAfterGray = true, lifeWeek = LifeWeek(1_562, 4_160)))
        // Un martes nunca es semana nueva; una semana que contó tampoco.
        assertThat(isWeekAfterGray(profile, listOf(daily), logs, dec(8))).isFalse()
        val full = (0..6).map { logOf(daily, NOV30.plusDays(it)) }
        assertThat(isWeekAfterGray(profile, listOf(daily), full, dec(7))).isFalse()
        assertThat(isWeekAfterGray(profile, listOf(daily), emptyList(), dec(7))).isTrue()
    }

    // ---- Palabras prohibidas ----

    /**
     * Todas las plantillas de tono con valores de ejemplo, más las de la celebración y los mensajes de
     * siempre. No entra `STREAK_EXPLANATION`: explica una regla («Tu récord no se pierde nunca.»), no habla de ti.
     */
    private fun allTemplates(): List<String> {
        val facts = listOf(true, false).flatMap { gray ->
            listOf(0L, 130L).flatMap { minutes ->
                listOf(0, 23).flatMap { record ->
                    listOf(week, null).map { AfterReview(minutes, record, gray, it) }
                }
            }
        }
        return Tone.entries.flatMap { tone ->
            listOf(morningReminderText(tone, week), morningReminderText(tone, null)) +
                listOf(0, 12).flatMap { streak ->
                    listOf(eveningReminderText(tone, streak, "Leer"), eveningReminderText(tone, streak, null))
                } +
                facts.map { afterReviewLine(tone, it) }
        } + listOf(
            completionMessage(45, Area.BODY),
            lateCompletionMessage(45, Area.BODY),
            YESTERDAY_CLOSED,
            HARD_MODE_HEADER,
            hardModeExample(true, 1_534, 4_160, 4),
            hardModeExample(false, null, 4_160, 0),
            fullDayMessage(225),
        ) + monthTemplates() + sampleMilestones().map { m ->
            milestoneText(m, totalMinutes = 186 * 60L + 35, areaMinutes = 50 * 60L + 20).let { "${it.title} ${it.detail}" }
        }
    }

    /** Líneas del sistema de Mes (D-040): todas las ramas de la semana y del mes, el sueño y la comparación. */
    private fun monthTemplates(): List<String> {
        val month = kotlinx.datetime.YearMonth(2026, 12)
        val h = com.isiteki.app.testing.habit("a", createdOn = LocalDate(2026, 11, 1))
        val nov = (1..30).map { com.isiteki.app.testing.logOf(h, LocalDate(2026, 11, it)) }
        val facts = { logs: List<com.isiteki.app.domain.model.HabitLog>, start: LocalDate ->
            MonthFacts(listOf(h), logs, emptyList(), emptyList(), dec(10), start)
        }
        val decLogs = (1..9).map { com.isiteki.app.testing.logOf(h, dec(it)) }
        val commitment = { possible: Int, openToday: Boolean -> WeekCommitment("a", emptyList(), 0, 7, false, false, possible, openToday) }
        val lines = listOf(
            monthNextStep(month, facts(nov + decLogs, LocalDate(2026, 11, 1))),
            monthNextStep(month, facts(nov + decLogs.take(8), LocalDate(2026, 11, 1))),
            monthNextStep(month, facts(decLogs.take(3), dec(1))),
        ) + WeekState.entries.flatMap { state ->
            listOf(0, 1, 3).flatMap { needed ->
                listOf(commitment(5, true), commitment(0, true), commitment(0, false)).map { c ->
                    weekNextStep(WeekOverview(dec(7), state, WeekCompletion(7, 10, true), needed, 0, emptyList(), listOf(c), emptyList()))
                }
            }
        } + listOf(
            sleepInsightText(SleepInsight(82, 55)),
            minutesDiffText(MonthComparison(month, 60, 50, 120, 0)),
            minutesDiffText(MonthComparison(month, 40, 50, 0, 90)),
            pointsText(MonthComparison(month, 40, 50, 0, 0)),
            pointsText(MonthComparison(month, 60, 50, 0, 0)),
        )
        return lines.filterNotNull().also { check(it.size >= 10) }
    }

    /** Un hito de ejemplo de **cada** [MilestoneType], con varios valores y todas las áreas. */
    private fun sampleMilestones(): List<Milestone> = MilestoneType.entries.flatMap { type ->
        when (type) {
            MilestoneType.GLOBAL_LEVEL -> listOf(2, 8, 30).map { Milestone(type, it, null, dec(9)) }
            MilestoneType.AREA_LEVEL -> Area.entries.flatMap { area -> listOf(2, 5).map { Milestone(type, it, area, dec(9)) } }
            MilestoneType.STREAK -> listOf(7, 30, 66, 100, 200, 300).map { Milestone(type, it, null, dec(9)) }
            MilestoneType.MASTERY -> Area.entries.map { Milestone(type, MASTERY_HOURS, it, dec(9)) }
        }
    }

    @Test
    fun `el test de tono cubre todos los tipos de hito`() {
        assertThat(sampleMilestones().map { it.type }.toSet()).containsExactlyElementsIn(MilestoneType.entries)
    }

    @Test
    fun `ninguna plantilla culpa ni compara con otra persona`() {
        val forbidden = listOf(
            Regex("""\beres\b"""),
            Regex("""siempre fallas"""),
            Regex("""\bnunca\b"""),
            Regex("""vas a acabar"""),
            // Comparaciones con otra persona.
            Regex("""\b(otros|otras|los demás|la gente|alguien más|tu amigo|tu amiga|que tú)\b"""),
            Regex("""\b(mejor|peor) que\b"""),
        )
        val templates = allTemplates()
        assertThat(templates.size).isAtLeast(60)
        val hits = templates.filter { t -> forbidden.any { it.containsMatchIn(t.lowercase()) } }
        assertThat(hits).isEmpty()
    }

    private fun LocalDate.plusDays(n: Int) = plus(n, DateTimeUnit.DAY)
}
