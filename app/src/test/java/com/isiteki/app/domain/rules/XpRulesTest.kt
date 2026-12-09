package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.testing.dec
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.junit.Test

class XpRulesTest {

    // Semana de referencia: 2026-11-30 es lunes; 2026-12-07 es el lunes siguiente.
    private fun dec(day: Int) = LocalDate(2026, 12, day)
    private val nov30 = LocalDate(2026, 11, 30)

    private fun log(habitId: String, date: LocalDate, type: HabitType, area: Area) =
        HabitLog(habitId = habitId, localDate = date, xpAwarded = xpFor(type), areaAtLog = area)

    // ---- XP ----

    @Test
    fun `xp por tipo de habito`() {
        assertThat(xpFor(HabitType.NON_NEGOTIABLE)).isEqualTo(20)
        assertThat(xpFor(HabitType.ASPIRATIONAL)).isEqualTo(15)
        assertThat(xpFor(HabitType.AVOID)).isEqualTo(15)
    }

    @Test
    fun `un habito hecho muestra la xp congelada y uno pendiente la de su tipo`() {
        val frozen = HabitLog("h", dec(7), xpAwarded = 12, areaAtLog = Area.HEALTH)
        assertThat(habitXp(HabitType.NON_NEGOTIABLE, frozen)).isEqualTo(12)
        assertThat(habitXp(HabitType.NON_NEGOTIABLE, null)).isEqualTo(20)
        assertThat(habitXp(HabitType.AVOID, null)).isEqualTo(15)
    }

    @Test
    fun `xp de un dia suma solo los registros de ese dia con su xp congelada`() {
        val logs = listOf(
            HabitLog("a", dec(7), xpAwarded = 12, areaAtLog = Area.HEALTH),
            log("b", dec(7), HabitType.ASPIRATIONAL, Area.TIME),
            log("a", dec(6), HabitType.NON_NEGOTIABLE, Area.HEALTH),
        )
        assertThat(xpOn(logs, dec(7))).isEqualTo(27)
        assertThat(xpOn(logs, dec(6))).isEqualTo(20)
        assertThat(xpOn(logs, dec(5))).isEqualTo(0)
        assertThat(xpOn(emptyList(), dec(7))).isEqualTo(0)
    }

    @Test
    fun `xp de un dia que cruza de mes y de año`() {
        val dec31 = LocalDate(2026, 12, 31)
        val jan1 = LocalDate(2027, 1, 1)
        val logs = listOf(log("a", dec31, HabitType.AVOID, Area.TIME), log("a", jan1, HabitType.NON_NEGOTIABLE, Area.TIME))
        assertThat(xpOn(logs, dec31)).isEqualTo(15)
        assertThat(xpOn(logs, jan1)).isEqualTo(20)
    }

    // ---- Niveles en los límites ----

    @Test
    fun `0 xp es nivel 1 sin progreso`() {
        assertThat(levelFromXp(0)).isEqualTo(LevelInfo(level = 1, xpIntoLevel = 0, xpForNext = 100))
    }

    @Test
    fun `99 xp sigue en nivel 1`() {
        assertThat(levelFromXp(99)).isEqualTo(LevelInfo(level = 1, xpIntoLevel = 99, xpForNext = 100))
    }

    @Test
    fun `100 xp sube a nivel 2`() {
        assertThat(levelFromXp(100)).isEqualTo(LevelInfo(level = 2, xpIntoLevel = 0, xpForNext = 200))
    }

    @Test
    fun `299 xp sigue en nivel 2`() {
        assertThat(levelFromXp(299)).isEqualTo(LevelInfo(level = 2, xpIntoLevel = 199, xpForNext = 200))
    }

    @Test
    fun `300 xp sube a nivel 3`() {
        assertThat(levelFromXp(300)).isEqualTo(LevelInfo(level = 3, xpIntoLevel = 0, xpForNext = 300))
    }

    @Test
    fun `del nivel 4 en adelante cada nivel cuesta 100 por n`() {
        assertThat(levelFromXp(599)).isEqualTo(LevelInfo(level = 3, xpIntoLevel = 299, xpForNext = 300))
        assertThat(levelFromXp(600)).isEqualTo(LevelInfo(level = 4, xpIntoLevel = 0, xpForNext = 400))
        assertThat(levelFromXp(999)).isEqualTo(LevelInfo(level = 4, xpIntoLevel = 399, xpForNext = 400))
        assertThat(levelFromXp(1_000)).isEqualTo(LevelInfo(level = 5, xpIntoLevel = 0, xpForNext = 500))
        // Nivel n empieza en 100 * n * (n - 1) / 2: el 10 en 4 500 y el 50 en 122 500.
        assertThat(levelFromXp(4_500)).isEqualTo(LevelInfo(level = 10, xpIntoLevel = 0, xpForNext = 1_000))
        assertThat(levelFromXp(122_499).level).isEqualTo(49)
        assertThat(levelFromXp(122_500)).isEqualTo(LevelInfo(level = 50, xpIntoLevel = 0, xpForNext = 5_000))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `xp negativa no es valida`() {
        levelFromXp(-1)
    }

    @Test
    fun `progreso hacia el siguiente nivel`() {
        assertThat(levelFromXp(150).progress).isWithin(0.0001f).of(0.25f)
    }

    // ---- Nivel global y por área ----

    @Test
    fun `nivel global y por area usan la misma formula`() {
        val logs = List(5) { log("salud", dec(1 + it), HabitType.NON_NEGOTIABLE, Area.HEALTH) } + // 100 Salud
            listOf(log("estudio", dec(1), HabitType.ASPIRATIONAL, Area.STUDY_WORK)) // 15 Estudio

        assertThat(globalLevel(logs, today = dec(31))).isEqualTo(LevelInfo(level = 2, xpIntoLevel = 15, xpForNext = 200))

        val byArea = areaLevels(logs, today = dec(31))
        assertThat(byArea.keys).containsExactlyElementsIn(Area.entries)
        assertThat(byArea[Area.HEALTH]).isEqualTo(LevelInfo(level = 2, xpIntoLevel = 0, xpForNext = 200))
        assertThat(byArea[Area.STUDY_WORK]).isEqualTo(LevelInfo(level = 1, xpIntoLevel = 15, xpForNext = 100))
        assertThat(byArea[Area.TIME]).isEqualTo(LevelInfo(level = 1, xpIntoLevel = 0, xpForNext = 100))
    }

    @Test
    fun `el area del nivel es la congelada en el registro`() {
        // El mismo hábito cambió de área: cada registro suma al área que tenía al registrarse.
        val logs = listOf(
            log("h", dec(1), HabitType.NON_NEGOTIABLE, Area.TIME),
            log("h", dec(2), HabitType.NON_NEGOTIABLE, Area.HOBBIES),
        )
        val byArea = areaLevels(logs, today = dec(31))
        assertThat(byArea[Area.TIME]!!.xpIntoLevel).isEqualTo(20)
        assertThat(byArea[Area.HOBBIES]!!.xpIntoLevel).isEqualTo(20)
    }

    @Test
    fun `nivel global y por area no cuentan XP de dias futuros - D-011`() {
        // 80 XP de Salud hasta el día 4 y 20 más fechados el día 6.
        val logs = List(4) { log("salud", dec(1 + it), HabitType.NON_NEGOTIABLE, Area.HEALTH) } +
            log("salud", dec(6), HabitType.NON_NEGOTIABLE, Area.HEALTH)

        assertThat(globalLevel(logs, today = dec(5)).level).isEqualTo(1)
        assertThat(areaLevels(logs, today = dec(5))[Area.HEALTH]!!.level).isEqualTo(1)
        assertThat(globalLevel(logs, today = dec(6)).level).isEqualTo(2)
        assertThat(areaLevels(logs, today = dec(6))[Area.HEALTH]!!.level).isEqualTo(2)
    }

    // ---- Racha ----

    @Test
    fun `ayer sin revisar queda pendiente y no gasta escudo hasta confirmarse`() {
        // Lun 7 cumplido, Mar 8 vacío, hoy Mié 9.
        val open = computeStreak(listOf(dec(7)), today = dec(9), isOpenDay = { isDayOpen(it, dec(9), emptySet()) })
        assertThat(open.statuses[dec(8)]).isEqualTo(DayStatus.PENDING)
        assertThat(open.shieldUsedThisWeek).isFalse()

        val closed = computeStreak(listOf(dec(7)), today = dec(9), isOpenDay = { isDayOpen(it, dec(9), setOf(dec(8))) })
        assertThat(closed.statuses[dec(8)]).isEqualTo(DayStatus.SHIELDED)
        assertThat(closed.shieldUsedThisWeek).isTrue()
        assertThat(closed.current).isEqualTo(1)
    }

    /** Racha con solo `today` abierto (ayer ya revisado), el caso que cubren estos tests. */
    private fun streakSeenFrom(
        completionDates: Collection<LocalDate>,
        today: LocalDate,
        isScheduledDay: (LocalDate) -> Boolean = { true },
    ) = computeStreak(completionDates, today, isOpenDay = { it == today }, isScheduledDay = isScheduledDay)

    @Test
    fun `sin registros no hay racha`() {
        assertThat(streakSeenFrom(emptyList(), today = dec(7)))
            .isEqualTo(StreakInfo(current = 0, best = 0, shieldUsedThisWeek = false))
    }

    @Test
    fun `dias seguidos suman racha`() {
        val dates = listOf(dec(7), dec(8), dec(9), dec(9)) // duplicado: 2 hábitos el mismo día
        val streak = streakSeenFrom(dates, today = dec(9))
        assertThat(streak.current).isEqualTo(3)
        assertThat(streak.best).isEqualTo(3)
        assertThat(streak.shieldUsedThisWeek).isFalse()
    }

    @Test
    fun `hoy sin completar no rompe la racha y queda pendiente`() {
        val streak = streakSeenFrom(listOf(dec(5), dec(6)), today = dec(7))
        assertThat(streak.current).isEqualTo(2)
        assertThat(streak.statuses[dec(7)]).isEqualTo(DayStatus.PENDING)
    }

    @Test
    fun `un dia fallado con escudo disponible no rompe la racha`() {
        // Lun 7, Mar 8, (Mié 9 fallado), Jue 10, Vie 11
        val streak = streakSeenFrom(listOf(dec(7), dec(8), dec(10), dec(11)), today = dec(11))
        assertThat(streak.current).isEqualTo(4)
        assertThat(streak.shieldUsedThisWeek).isTrue()
        assertThat(streak.statuses[dec(9)]).isEqualTo(DayStatus.SHIELDED)
    }

    @Test
    fun `racha rota sin escudo`() {
        // Lun 7 ok, Mar 8 fallado (gasta escudo), Mié 9 fallado (sin escudo: se rompe), Jue 10 ok
        val streak = streakSeenFrom(listOf(dec(5), dec(6), dec(7), dec(10)), today = dec(10))
        assertThat(streak.current).isEqualTo(1)
        assertThat(streak.best).isEqualTo(3)
        assertThat(streak.shieldUsedThisWeek).isTrue()
        assertThat(streak.statuses[dec(9)]).isEqualTo(DayStatus.MISSED)
    }

    @Test
    fun `el escudo esta disponible mientras no se gaste en la semana de hoy`() {
        assertThat(StreakInfo(current = 0, best = 0, shieldUsedThisWeek = false).shieldAvailable).isTrue()
        assertThat(StreakInfo(current = 3, best = 3, shieldUsedThisWeek = true).shieldAvailable).isFalse()
        // Sin registros nunca se gasta.
        assertThat(streakSeenFrom(emptyList(), today = dec(7)).shieldAvailable).isTrue()
    }

    @Test
    fun `el cambio de semana repone el escudo`() {
        // Vie 4 y Sáb 5 ok, Dom 6 fallado (escudo de la semana del 30/11),
        // Lun 7 ok, Mar 8 fallado (escudo nuevo de la semana del 7/12), Mié 9 ok.
        val streak = streakSeenFrom(listOf(dec(4), dec(5), dec(7), dec(9)), today = dec(9))
        assertThat(streak.current).isEqualTo(4)
        assertThat(streak.shieldUsedThisWeek).isTrue()
    }

    @Test
    fun `el escudo no se gasta si no hay racha que salvar`() {
        // Vie 4 ok; Sáb 5 fallado (escudo de su semana); Dom 6 fallado: racha rota.
        // Lun 7 fallado con racha 0: NO gasta el escudo de la nueva semana.
        // Mar 8 ok; Mié 9 fallado: ese escudo lo salva; Jue 10 ok.
        val streak = streakSeenFrom(listOf(dec(4), dec(8), dec(10)), today = dec(10))
        assertThat(streak.current).isEqualTo(2)
        assertThat(streak.best).isEqualTo(2)
        assertThat(streak.shieldUsedThisWeek).isTrue()
    }

    @Test
    fun `dias sin habitos programados son neutros`() {
        val weekdays = setOf(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
        )
        val dates = listOf(nov30, dec(1), dec(2), dec(3), dec(4), dec(7))
        val streak = streakSeenFrom(dates, today = dec(7), isScheduledDay = { it.dayOfWeek in weekdays })
        assertThat(streak.current).isEqualTo(6)
        assertThat(streak.shieldUsedThisWeek).isFalse()
        assertThat(streak.statuses[dec(5)]).isEqualTo(DayStatus.NEUTRAL)
    }

    @Test
    fun `semana empieza en lunes`() {
        assertThat(weekStart(dec(6))).isEqualTo(nov30) // domingo -> lunes anterior
        assertThat(weekStart(dec(7))).isEqualTo(dec(7)) // lunes -> mismo día
    }

    @Test
    fun `semana que cruza de año`() {
        // 2027-01-01 es viernes: su semana empieza el lunes 2026-12-28.
        assertThat(weekStart(LocalDate(2027, 1, 1))).isEqualTo(LocalDate(2026, 12, 28))
    }

    @Test
    fun `racha y escudo en una semana que cruza de año`() {
        // Semana del lunes 2026-12-28 al domingo 2027-01-03; la siguiente empieza el lunes 4.
        fun d(y: Int, m: Int, day: Int) = LocalDate(y, m, day)
        val done = listOf(24, 25, 26, 27, 28, 30, 31).map { d(2026, 12, it) } +
            listOf(2, 3, 5).map { d(2027, 1, it) }
        val streak = streakSeenFrom(done, today = d(2027, 1, 5))

        // Mar 29/12 fallado: gasta el escudo de la semana del 28/12.
        assertThat(streak.statuses[d(2026, 12, 29)]).isEqualTo(DayStatus.SHIELDED)
        // Vie 1/1 fallado en la MISMA semana (el año nuevo no la parte): sin escudo, se rompe.
        assertThat(streak.statuses[d(2027, 1, 1)]).isEqualTo(DayStatus.MISSED)
        // Lun 4/1 fallado: semana nueva, escudo nuevo.
        assertThat(streak.statuses[d(2027, 1, 4)]).isEqualTo(DayStatus.SHIELDED)
        assertThat(streak.best).isEqualTo(7) // del 24 al 31 de diciembre
        assertThat(streak.current).isEqualTo(3) // 2, 3 y 5 de enero
        assertThat(streak.shieldUsedThisWeek).isTrue()
    }
}
