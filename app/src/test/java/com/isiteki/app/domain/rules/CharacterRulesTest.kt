package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Test

class CharacterRulesTest {

    private fun hours(vararg pairs: Pair<Area, Int>): Map<Area, Long> = pairs.associate { (a, h) -> a to h * 60L }

    @Test
    fun `sin ninguna frase no hay camino`() {
        assertThat(futureSelfProgress(emptyList(), hours(Area.BODY to 100))).isNull()
        assertThat(futureSelfProgress(emptyFutureSelf(), hours(Area.BODY to 100))).isNull()
        assertThat(futureSelfProgress(listOf(FutureSelf(Area.BODY, "   ", 500)), hours(Area.BODY to 100))).isNull()
    }

    @Test
    fun `solo cuentan las areas con frase`() {
        val self = listOf(FutureSelf(Area.BODY, "Corro un maratón", 500), FutureSelf(Area.MIND, "", 500))
        val p = futureSelfProgress(self, hours(Area.BODY to 90, Area.MIND to 400))!!
        assertThat(p.doneMinutes).isEqualTo(90 * 60L)
        assertThat(p.goalMinutes).isEqualTo(500 * 60L)
        assertThat(p.percent).isEqualTo(18)
    }

    @Test
    fun `las horas por encima de la meta de un area no compensan otra`() {
        val self = listOf(FutureSelf(Area.BODY, "Fuerte", 100), FutureSelf(Area.CAREER, "Senior", 300))
        val p = futureSelfProgress(self, hours(Area.BODY to 250, Area.CAREER to 30))!!
        assertThat(p.doneMinutes).isEqualTo(130 * 60L)
        assertThat(p.percent).isEqualTo(32)
        val full = futureSelfProgress(self, hours(Area.BODY to 900, Area.CAREER to 300))!!
        assertThat(full.percent).isEqualTo(100)
        assertThat(full.fraction).isEqualTo(1f)
    }

    @Test
    fun `el porcentaje se redondea hacia abajo y un area sin horas cuenta como cero`() {
        val self = listOf(FutureSelf(Area.FAMILY, "Presente", 300))
        assertThat(futureSelfProgress(self, emptyMap())!!.percent).isEqualTo(0)
        assertThat(futureSelfProgress(self, mapOf(Area.FAMILY to 300 * 60L - 1))!!.percent).isEqualTo(99)
    }

    // ---- Partículas ----

    @Test
    fun `las particulas salen del nivel global`() {
        assertThat((1..4).map { particlesFor(it) }.toSet()).containsExactly(CharacterParticles(0))
        assertThat(particlesFor(5)).isEqualTo(CharacterParticles(6))
        assertThat(particlesFor(9)).isEqualTo(CharacterParticles(6))
        assertThat(particlesFor(10)).isEqualTo(CharacterParticles(12))
        assertThat(particlesFor(19)).isEqualTo(CharacterParticles(12))
        assertThat(particlesFor(20)).isEqualTo(CharacterParticles(20, halo = true))
        assertThat(particlesFor(40)).isEqualTo(CharacterParticles(20, halo = true))
    }

    @Test
    fun `solo los niveles 5, 10 y 20 desbloquean particulas`() {
        assertThat((1..30).filter { unlocksParticles(it) }).containsExactly(5, 10, 20).inOrder()
    }

    // ---- Horas por hábito y últimos 30 días ----

    private val train = habit("train", area = Area.BODY, minutes = 60)
    private val read = habit("read", area = Area.MIND, minutes = 30)

    @Test
    fun `las horas de cada habito usan el area congelada del registro`() {
        val logs = listOf(
            logOf(train, dec(1)),
            logOf(train, dec(2)),
            // Antes de pasar a Cuerpo, «read» era de Cuerpo: esa hora cuenta en Cuerpo.
            HabitLog("read", dec(3), 90, Area.BODY),
            logOf(read, dec(4)),
        )
        assertThat(habitMinutesInArea(listOf(train, read), logs, Area.BODY, dec(9)))
            .containsExactly(HabitMinutes("train", "Hábito train", 120), HabitMinutes("read", "Hábito read", 90)).inOrder()
        assertThat(habitMinutesInArea(listOf(train, read), logs, Area.MIND, dec(9)))
            .containsExactly(HabitMinutes("read", "Hábito read", 30))
        assertThat(habitMinutesInArea(listOf(train, read), logs, Area.FAMILY, dec(9))).isEmpty()
    }

    @Test
    fun `las horas por habito no cuentan registros futuros`() {
        val logs = listOf(logOf(train, dec(1)), logOf(train, dec(10)))
        assertThat(habitMinutesInArea(listOf(train), logs, Area.BODY, dec(9)).single().minutes).isEqualTo(60)
    }

    @Test
    fun `ultimos 30 dias incluye hoy y deja fuera el dia 31 y el futuro`() {
        val logs = listOf(
            HabitLog("train", LocalDate(2026, 11, 9), 60, Area.BODY), // día 31 contando hoy: fuera
            HabitLog("train", LocalDate(2026, 11, 10), 45, Area.BODY), // día 30: dentro
            HabitLog("train", dec(9), 30, Area.BODY), // hoy
            HabitLog("train", dec(10), 60, Area.BODY), // futuro
            HabitLog("read", dec(9), 30, Area.MIND),
        )
        assertThat(recentAreaMinutes(logs, Area.BODY, dec(9))).isEqualTo(75)
        assertThat(recentAreaMinutes(emptyList(), Area.BODY, dec(9))).isEqualTo(0)
    }

    // ---- Récords de semanas ----

    @Test
    fun `la mejor semana y las que contaron solo miran semanas cerradas`() {
        // Diario desde el lunes 30 nov. Semana 1 (30 nov a 6 dic): 7 de 7. Semana 2 (7 a 13): 4 de 7.
        val logs = (0 until 7).map { logOf(train, NOV30.plus(it, DateTimeUnit.DAY)) } +
            (7 until 11).map { logOf(train, NOV30.plus(it, DateTimeUnit.DAY)) }
        // El miércoles 9 la semana 2 sigue abierta: no cuenta.
        assertThat(weekRecords(listOf(train), logs, NOV30, dec(9))).isEqualTo(WeekRecords(100, 1))
        // El lunes 14 ya está cerrada: 57 %, no cuenta.
        assertThat(weekRecords(listOf(train), logs, NOV30, dec(14))).isEqualTo(WeekRecords(100, 1))
        assertThat(weekRecords(listOf(train), logs.drop(1), NOV30, dec(14))).isEqualTo(WeekRecords(85, 1))
    }

    @Test
    fun `sin semanas cerradas no hay mejor semana`() {
        assertThat(weekRecords(listOf(train), emptyList(), NOV30, dec(6))).isEqualTo(WeekRecords(null, 0))
        assertThat(weekRecords(emptyList(), emptyList(), NOV30, dec(14))).isEqualTo(WeekRecords(null, 0))
    }
}
