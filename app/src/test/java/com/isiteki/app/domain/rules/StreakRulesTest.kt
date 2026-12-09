package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.junit.Test

class StreakRulesTest {

    // Semana de referencia: 2026-11-30 es lunes; 2026-12-07 es el lunes siguiente.
    private fun dec(day: Int) = LocalDate(2026, 12, day)
    private val nov30 = LocalDate(2026, 11, 30)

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
