package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Completion
import com.isiteki.app.domain.model.Difficulty
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.junit.Test

class XpRulesTest {

    // Semana de referencia: 2026-11-30 es lunes; 2026-12-07 es el lunes siguiente.
    private fun dec(day: Int) = LocalDate(2026, 12, day)
    private val nov30 = LocalDate(2026, 11, 30)

    // ---- XP ----

    @Test
    fun `xp por dificultad`() {
        assertThat(xpFor(Difficulty.EASY)).isEqualTo(10)
        assertThat(xpFor(Difficulty.MEDIUM)).isEqualTo(20)
        assertThat(xpFor(Difficulty.HARD)).isEqualTo(30)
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

    @Test(expected = IllegalArgumentException::class)
    fun `xp negativa no es valida`() {
        levelFromXp(-1)
    }

    // ---- Nivel global y por área ----

    @Test
    fun `nivel global y por area usan la misma formula`() {
        val missionAreas = mapOf(1L to Area.HEALTH, 2L to Area.STUDY_WORK)
        val completions = List(5) { Completion(missionId = 1L, date = dec(1 + it), xp = 20) } + // 100 Salud
            listOf(Completion(missionId = 2L, date = dec(1), xp = 30)) // 30 Estudio

        assertThat(globalLevel(completions)).isEqualTo(LevelInfo(level = 2, xpIntoLevel = 30, xpForNext = 200))

        val byArea = areaLevels(completions, missionAreas)
        assertThat(byArea.keys).containsExactlyElementsIn(Area.entries)
        assertThat(byArea[Area.HEALTH]).isEqualTo(LevelInfo(level = 2, xpIntoLevel = 0, xpForNext = 200))
        assertThat(byArea[Area.STUDY_WORK]).isEqualTo(LevelInfo(level = 1, xpIntoLevel = 30, xpForNext = 100))
        assertThat(byArea[Area.TIME]).isEqualTo(LevelInfo(level = 1, xpIntoLevel = 0, xpForNext = 100))
    }

    // ---- Racha ----

    @Test
    fun `sin completions no hay racha`() {
        assertThat(computeStreak(emptyList(), today = dec(7)))
            .isEqualTo(StreakInfo(current = 0, best = 0, shieldUsedThisWeek = false))
    }

    @Test
    fun `dias seguidos suman racha`() {
        val dates = listOf(dec(7), dec(8), dec(9), dec(9)) // duplicado: 2 misiones el mismo día
        assertThat(computeStreak(dates, today = dec(9)))
            .isEqualTo(StreakInfo(current = 3, best = 3, shieldUsedThisWeek = false))
    }

    @Test
    fun `hoy sin completar no rompe la racha`() {
        val dates = listOf(dec(5), dec(6))
        assertThat(computeStreak(dates, today = dec(7)))
            .isEqualTo(StreakInfo(current = 2, best = 2, shieldUsedThisWeek = false))
    }

    @Test
    fun `un dia fallado con escudo disponible no rompe la racha`() {
        // Lun 7, Mar 8, (Mié 9 fallado), Jue 10, Vie 11
        val dates = listOf(dec(7), dec(8), dec(10), dec(11))
        assertThat(computeStreak(dates, today = dec(11)))
            .isEqualTo(StreakInfo(current = 4, best = 4, shieldUsedThisWeek = true))
    }

    @Test
    fun `racha rota sin escudo`() {
        // Lun 7 ok, Mar 8 fallado (gasta escudo), Mié 9 fallado (sin escudo: se rompe), Jue 10 ok
        val dates = listOf(dec(5), dec(6), dec(7), dec(10))
        assertThat(computeStreak(dates, today = dec(10)))
            .isEqualTo(StreakInfo(current = 1, best = 3, shieldUsedThisWeek = true))
    }

    @Test
    fun `el cambio de semana repone el escudo`() {
        // Vie 4 y Sáb 5 ok, Dom 6 fallado (escudo de la semana del 30/11),
        // Lun 7 ok, Mar 8 fallado (escudo nuevo de la semana del 7/12), Mié 9 ok.
        val dates = listOf(dec(4), dec(5), dec(7), dec(9))
        assertThat(computeStreak(dates, today = dec(9)))
            .isEqualTo(StreakInfo(current = 4, best = 4, shieldUsedThisWeek = true))
    }

    @Test
    fun `el escudo no se gasta si no hay racha que salvar`() {
        // Vie 4 ok; Sáb 5 fallado (escudo de su semana); Dom 6 fallado: racha rota.
        // Lun 7 fallado con racha 0: NO gasta el escudo de la nueva semana.
        // Mar 8 ok; Mié 9 fallado: ese escudo lo salva; Jue 10 ok.
        val dates = listOf(dec(4), dec(8), dec(10))
        assertThat(computeStreak(dates, today = dec(10)))
            .isEqualTo(StreakInfo(current = 2, best = 2, shieldUsedThisWeek = true))
    }

    @Test
    fun `dias sin misiones programadas son neutros`() {
        // Misiones solo de lunes a viernes. Fin de semana sin completar: ni rompe ni gasta escudo.
        val weekdays = setOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
        )
        val dates = listOf(nov30, dec(1), dec(2), dec(3), dec(4), dec(7))
        val streak = computeStreak(dates, today = dec(7)) { it.dayOfWeek in weekdays }
        assertThat(streak).isEqualTo(StreakInfo(current = 6, best = 6, shieldUsedThisWeek = false))
    }

    @Test
    fun `completar en un dia sin programar tambien suma`() {
        val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        val dates = listOf(dec(4), dec(5), dec(7)) // Vie, Sáb (no programado), Lun
        val streak = computeStreak(dates, today = dec(7)) { it.dayOfWeek in weekdays }
        assertThat(streak).isEqualTo(StreakInfo(current = 3, best = 3, shieldUsedThisWeek = false))
    }

    @Test
    fun `semana empieza en lunes`() {
        assertThat(weekStart(dec(6))).isEqualTo(nov30) // domingo -> lunes anterior
        assertThat(weekStart(dec(7))).isEqualTo(dec(7)) // lunes -> mismo día
    }
}
