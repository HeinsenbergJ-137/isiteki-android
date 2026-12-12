package com.isiteki.app.debugtools

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.rules.AreaRank
import com.isiteki.app.domain.rules.DayCompletion
import com.isiteki.app.domain.rules.DayHeatKind
import com.isiteki.app.domain.rules.DayStatus
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.MonthFacts
import com.isiteki.app.domain.rules.ProgressSnapshot
import com.isiteki.app.domain.rules.SLEEP_INSIGHT_MIN_GAP
import com.isiteki.app.domain.rules.WeekState
import com.isiteki.app.domain.rules.achievedMilestones
import com.isiteki.app.domain.rules.areaRank
import com.isiteki.app.domain.rules.celebrationQueue
import com.isiteki.app.domain.rules.checkLog
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.dayCompletion
import com.isiteki.app.domain.rules.isScheduled
import com.isiteki.app.domain.rules.leadHabitOn
import com.isiteki.app.domain.rules.lifeMarksByWeek
import com.isiteki.app.domain.rules.milestonesToStore
import com.isiteki.app.domain.rules.monthHeat
import com.isiteki.app.domain.rules.monthNextStep
import com.isiteki.app.domain.rules.monthVsPrevious
import com.isiteki.app.domain.rules.monthWeeks
import com.isiteki.app.domain.rules.nextDay
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.domain.rules.reflectionLine
import com.isiteki.app.domain.rules.sleepInsight
import com.isiteki.app.domain.rules.validateLifeMark
import com.isiteki.app.domain.rules.weekCompletion
import com.isiteki.app.domain.rules.weekStart
import com.isiteki.app.domain.rules.weeklyProgress
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.minusMonth
import kotlinx.datetime.plus
import kotlinx.datetime.yearMonth
import org.junit.Test

/** Cada escenario del modo prueba deja la racha, el récord, el escudo y el % de semana que promete (D-019). */
class ScenariosTest {

    private val tuesday = LocalDate(2026, 12, 8)
    private val monday = LocalDate(2026, 12, 7)
    private val sunday = LocalDate(2026, 12, 13)

    private fun progress(data: ScenarioData, today: LocalDate = data.today, extraReviews: List<MorningReview> = emptyList()) =
        computeProgress(data.habits, data.logs, data.reviews + extraReviews, today)

    private fun ScenarioData.withLog(index: Int, date: LocalDate = today): ScenarioData {
        val h = habits[index].habit
        return copy(logs = logs + HabitLog(h.id, date, h.minutes, h.area))
    }

    private fun weekPercent(data: ScenarioData): Int? = weekCompletion(data.habits, data.logs, weekStart(data.today)).percent

    private fun build(id: String, realToday: LocalDate) = Scenarios.byId(id).build(realToday)

    @Test
    fun `racha de 6 - 6 seguidos, hoy pendiente y al marcar 1 pasa a 7`() {
        val data = build(Scenarios.STREAK_6, tuesday)
        assertThat(data.today).isEqualTo(tuesday)
        progress(data).streak.let {
            assertThat(it.current).isEqualTo(6)
            assertThat(it.best).isEqualTo(6)
            assertThat(it.shieldAvailable).isTrue()
        }
        assertThat(data.logs.none { it.localDate == tuesday }).isTrue()
        assertThat(progress(data.withLog(0)).streak.current).isEqualTo(7)
    }

    @Test
    fun `a punto de subir - racha 6 y Cuerpo a 10 min del nivel 2, al marcar Entrenar salen 7 DIAS y el nivel en cola`() {
        val data = build(Scenarios.ABOUT_TO_LEVEL_UP, tuesday)
        val before = progress(data)
        assertThat(before.streak.current).isEqualTo(6)
        assertThat(before.streak.best).isEqualTo(6)
        assertThat(before.streak.shieldAvailable).isTrue()
        before.areas.getValue(Area.BODY).let {
            assertThat(it.level).isEqualTo(1)
            assertThat(it.minutesToNext).isEqualTo(10)
        }
        assertThat(data.logs.none { it.localDate == tuesday }).isTrue()
        // El 65 cabe en el plan del día de un hábito de 45 (hasta 90, D-028).
        assertThat(data.logs.maxOf { it.minutes }).isEqualTo(65)

        // Al cargar, lo ya alcanzado se guarda sin mostrarse; al marcar Entrenar, la cola.
        val seeded = milestonesToStore(achievedMilestones(data.logs, before.streak, tuesday), emptySet(), firstTime = true)
        val train = data.habits.indexOfFirst { it.habit.area == Area.BODY }
        val after = data.withLog(train)
        val now = achievedMilestones(after.logs, progress(after).streak, tuesday)
        val stored = seeded + milestonesToStore(now, seeded, firstTime = false)
        assertThat(celebrationQueue(stored, now.map { it.id }.toSet()).map { it.id })
            .containsExactly("STREAK|7", "AREA_LEVEL|2|BODY").inOrder()
        assertThat(progress(after).areas.getValue(Area.BODY).level).isEqualTo(2)
    }

    @Test
    fun `racha 12 con escudo usado - si hoy se falla y se cierra, la racha se rompe y el récord sigue en 12`() {
        listOf(tuesday, monday, sunday).forEach { real ->
            val data = build(Scenarios.STREAK_12_SHIELD_USED, real)
            progress(data).streak.let {
                assertThat(it.current).isEqualTo(12)
                assertThat(it.best).isEqualTo(12)
                assertThat(it.shieldAvailable).isFalse()
                assertThat(it.shieldUsedOn).isEqualTo(data.today.previousDay())
            }
            // Hoy sin marcar y cerrado: +2 días, o +1 día y confirmar la revisión de hoy.
            val twoDaysLater = data.today.nextDay().nextDay()
            progress(data, today = twoDaysLater).streak.let {
                assertThat(it.current).isEqualTo(0)
                assertThat(it.best).isEqualTo(12)
            }
            val closedByReview = listOf(MorningReview(data.today, null))
            assertThat(progress(data, today = data.today.nextDay(), extraReviews = closedByReview).streak.current).isEqualTo(0)
        }
    }

    @Test
    fun `racha 12 - si hoy es lunes, la fecha simulada pasa al martes para que el fallo caiga en esta semana`() {
        assertThat(build(Scenarios.STREAK_12_SHIELD_USED, monday).today).isEqualTo(tuesday)
        assertThat(build(Scenarios.STREAK_12_SHIELD_USED, tuesday).today).isEqualTo(tuesday)
    }

    @Test
    fun `escudo disponible - racha 5 y escudo libre y si hoy se falla y se cierra, el escudo lo salva`() {
        val data = build(Scenarios.SHIELD_AVAILABLE, tuesday)
        progress(data).streak.let {
            assertThat(it.current).isEqualTo(5)
            assertThat(it.best).isEqualTo(5)
            assertThat(it.shieldAvailable).isTrue()
        }
        val later = progress(data, today = tuesday.nextDay().nextDay()).streak
        assertThat(later.current).isEqualTo(5)
        assertThat(later.shieldAvailable).isFalse()
        assertThat(later.shieldUsedOn).isEqualTo(tuesday)
        val closedByReview = listOf(MorningReview(tuesday, null))
        progress(data, today = tuesday.nextDay(), extraReviews = closedByReview).streak.let {
            assertThat(it.current).isEqualTo(5)
            assertThat(it.shieldAvailable).isFalse()
        }
    }

    @Test
    fun `escudo disponible un domingo - el domingo fallado lo salva su escudo y el de la semana nueva sigue libre`() {
        val data = build(Scenarios.SHIELD_AVAILABLE, sunday)
        assertThat(data.today).isEqualTo(sunday)
        assertThat(progress(data).streak.current).isEqualTo(5)
        val tuesdayAfter = sunday.nextDay().nextDay()
        val later = progress(data, today = tuesdayAfter).streak
        assertThat(later.current).isEqualTo(5)
        assertThat(later.statuses[sunday]).isEqualTo(DayStatus.SHIELDED)
        assertThat(later.shieldAvailable).isTrue()
    }

    @Test
    fun `racha rota - récord 23 hace un mes y racha 0`() {
        val data = build(Scenarios.BROKEN_RECORD_23, tuesday)
        progress(data).streak.let {
            assertThat(it.current).isEqualTo(0)
            assertThat(it.best).isEqualTo(23)
        }
        assertThat(data.logs.maxOf { it.localDate }).isEqualTo(LocalDate(2026, 11, 7))
    }

    @Test
    fun `semana al 69 - domingo con 69 y al marcar el pendiente pasa a contar`() {
        listOf(tuesday, monday, sunday).forEach { real ->
            val data = build(Scenarios.WEEK_69, real)
            assertThat(data.today).isEqualTo(sunday)
            val before = weekCompletion(data.habits, data.logs, weekStart(sunday))
            assertThat(before.percent).isEqualTo(69)
            assertThat(before.counts).isFalse()
            // Hoy solo queda un hábito programado y está sin marcar.
            val pendingToday = data.habits.filter { isScheduled(it, sunday) }
            assertThat(pendingToday).hasSize(1)
            assertThat(data.logs.none { it.localDate == sunday }).isTrue()
            val after = weekCompletion(data.habits, data.withLog(data.habits.indexOf(pendingToday.single())).logs, weekStart(sunday))
            assertThat(after.counts).isTrue()
            assertThat(weekPercent(data)).isEqualTo(69)
        }
    }

    @Test
    fun `semana parcial - 6 por semana desde el jueves exige 4 y 2 por semana desde el sábado exige 1`() {
        val data = build(Scenarios.PARTIAL_WEEK, tuesday)
        assertThat(data.today).isEqualTo(sunday)
        assertThat(data.habits[0].habit.createdOn.dayOfWeek).isEqualTo(DayOfWeek.THURSDAY)
        assertThat(data.habits[1].habit.createdOn.dayOfWeek).isEqualTo(DayOfWeek.SATURDAY)
        val six = weeklyProgress(data.habits[0], data.logs, sunday)!!
        val two = weeklyProgress(data.habits[1], data.logs, sunday)!!
        assertThat(six.label).isEqualTo("0/4")
        assertThat(six.isPartial).isTrue()
        assertThat(two.label).isEqualTo("0/1")
        assertThat(two.isPartial).isTrue()
        assertThat(weekCompletion(data.habits, data.logs, weekStart(sunday)).expected).isEqualTo(5)
    }

    @Test
    fun `ayer olvidado - hoy 2 de 4, ayer 1 de 4 y ayer sigue abierto`() {
        val data = build(Scenarios.FORGOTTEN_YESTERDAY, tuesday)
        assertThat(dayCompletion(data.habits, data.logs, tuesday)).isEqualTo(DayCompletion(done = 2, scheduled = 4))
        assertThat(dayCompletion(data.habits, data.logs, monday)).isEqualTo(DayCompletion(done = 1, scheduled = 4))
        // Ayer sigue abierto: se puede marcar desde la pestaña AYER (D-016, D-022).
        data.habits.forEach { assertThat(checkLog(it, monday, tuesday, emptySet())).isEqualTo(LogCheck.OK) }
        assertThat(data.reviews).isEmpty()
        val p: ProgressSnapshot = progress(data)
        assertThat(p.streak.current).isEqualTo(2)
    }

    @Test
    fun `vacio - sin perfil`() {
        val data = build(Scenarios.EMPTY, tuesday)
        assertThat(data.profile).isNull()
        assertThat(data.habits).isEmpty()
    }

    @Test
    fun `todos los escenarios tienen id único y perfil Prueba nacido el 15-06-1995`() {
        assertThat(Scenarios.all.map { it.info.id }.toSet()).hasSize(Scenarios.all.size)
        assertThat(Scenarios.all).hasSize(11)
        Scenarios.all.mapNotNull { it.build(tuesday).profile }.forEach {
            assertThat(it.name).isEqualTo("Prueba")
            assertThat(it.birthDate).isEqualTo(LocalDate(1995, 6, 15))
        }
    }

    @Test
    fun `mes lleno - 6 habitos de los 3 tipos, racha 22, record 22, escudo libre y semana al 73`() {
        listOf(tuesday, monday, sunday).forEach { real ->
            val data = build(Scenarios.FULL_MONTH, real)
            assertThat(data.today).isEqualTo(sunday)
            assertThat(data.habits).hasSize(6)
            assertThat(
                data.habits.map {
                    it.habit.type
                }.toSet(),
            ).containsExactly(HabitType.NON_NEGOTIABLE, HabitType.ASPIRATIONAL, HabitType.AVOID)
            assertThat(data.habits.map { it.schedules.single().cadence is Cadence.TimesPerWeek }.toSet()).containsExactly(true, false)
            progress(data).streak.let {
                assertThat(it.current).isEqualTo(22)
                assertThat(it.best).isEqualTo(22)
                assertThat(it.shieldAvailable).isTrue()
            }
            val week = weekCompletion(data.habits, data.logs, weekStart(sunday))
            assertThat(week.percent).isEqualTo(73)
            assertThat(week.counts).isTrue()
            // Con huecos: hay días fijos que tocaban sin registro, y hoy está sin marcar.
            val start = weekStart(sunday).minus(28, DateTimeUnit.DAY)
            val missing = data.habits.filter { isScheduled(it, start.plus(1, DateTimeUnit.DAY)) }
                .count { h -> data.logs.none { it.habitId == h.habit.id && it.localDate == start.plus(1, DateTimeUnit.DAY) } }
            assertThat(missing).isGreaterThan(0)
            assertThat(data.logs.none { it.localDate == sunday }).isTrue()
            // Sueño, lo mejor del día, mantra y objetivos, y un hábito quitado de un día.
            assertThat(data.reviews.count { it.sleepHours != null }).isAtLeast(20)
            assertThat(data.reviews.maxOf { it.reviewedDate }).isEqualTo(sunday.minus(2, DateTimeUnit.DAY))
            assertThat(data.dayNotes).isNotEmpty()
            assertThat(data.monthPlans.single().mantra).isEqualTo("Una cosa a la vez.")
            assertThat(data.monthPlans.single().goals).hasSize(3)
            assertThat(data.dayPlans.single().skipped).isTrue()
        }
    }

    @Test
    fun `mes lleno - Mes de un vistazo llena el calendario, las semanas, la frase de sueño y FRENTE A NOVIEMBRE`() {
        listOf(sunday, LocalDate(2027, 1, 3), LocalDate(2026, 11, 30)).forEach { real -> fullMonthShowsEverything(real) }
    }

    private fun fullMonthShowsEverything(real: LocalDate) {
        val data = build(Scenarios.FULL_MONTH, real)
        val facts = MonthFacts(data.habits, data.logs, data.dayPlans, data.reviews, data.today, data.profile!!.startDate)
        val december = data.today.yearMonth
        val kinds = monthHeat(december, facts).map { it.kind }.toSet()
        assertThat(kinds).containsAtLeast(DayHeatKind.FULL, DayHeatKind.PARTIAL, DayHeatKind.FUTURE)
        assertThat(monthWeeks(december, facts).map { it.state }).containsAtLeast(WeekState.CURRENT, WeekState.FUTURE)
        val insight = sleepInsight(december.days, facts)
        assertThat(insight).isNotNull()
        assertThat(insight!!.enough - insight.less).isAtLeast(SLEEP_INSIGHT_MIN_GAP)
        val comparison = monthVsPrevious(december, facts)!!
        assertThat(comparison.previous).isEqualTo(december.minusMonth())
        assertThat(comparison.previousPercent).isNotNull()
        assertThat(monthNextStep(december, facts)).isNotNull()
    }

    @Test
    fun `rangos y marcas - un area por rango (Cuerpo en DOMINIO), Leer protagonista, 3 marcas y la reflexion del mes anterior`() {
        val data = build(Scenarios.RANKS_AND_MARKS, tuesday)
        val p = progress(data)
        val ranks = Area.entries.associateWith { areaRank(p.areas.getValue(it)) }
        assertThat(ranks).containsExactly(
            Area.BODY,
            AreaRank.DOMINIO,
            Area.MIND,
            AreaRank.B,
            Area.CAREER,
            AreaRank.C,
            Area.FAMILY,
            AreaRank.E,
        )
        // Todos los días hasta ayer con registro: racha de 260, hoy pendiente.
        assertThat(p.streak.current).isEqualTo(RANKS_HISTORY_DAYS)
        assertThat(data.logs.none { it.localDate == tuesday }).isTrue()
        val read = data.habits.single { it.habit.title == "Leer" }.habit.id
        assertThat(leadHabitOn(data.monthPlans, data.habits, tuesday)).isEqualTo(read)
        val previous = data.monthPlans.single { it.month == YearMonth(2026, 11) }
        assertThat(reflectionLine(previous.reflection)).isEqualTo("[FOCO 7 · ENERGÍA 5 · AVANCE 8]")
        val birth = LocalDate(1995, 6, 15)
        assertThat(data.lifeMarks).hasSize(3)
        data.lifeMarks.forEach { assertThat(validateLifeMark(it.date, it.label, birth, 80, otherMarks = 2)).isEmpty() }
        assertThat(lifeMarksByWeek(data.lifeMarks, birth, 80)).hasSize(3)
    }
}
