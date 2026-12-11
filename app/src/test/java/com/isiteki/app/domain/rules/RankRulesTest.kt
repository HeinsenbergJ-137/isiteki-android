package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

// Rangos por área (D-039): tramos por nivel de área y DOMINIO desde 1.000 h.
class RankRulesTest {

    /** Rango con los minutos de [minutes], con su nivel de la curva de área. */
    private fun rankAt(minutes: Long): AreaRank = areaRank(levelFor(minutes, LevelCurve.AREA))

    /** 29,9 h = 1.794 min; 30 h = 1.800 min. */
    private fun h(hours: Double): Long = Math.round(hours * 60)

    @Test
    fun `nivel 1 sin horas es E`() {
        assertThat(areaRank(1, 0)).isEqualTo(AreaRank.E)
        assertThat(rankAt(0)).isEqualTo(AreaRank.E)
    }

    @Test
    fun `cada limite de horas cambia de letra justo en su minuto`() {
        val limits = listOf(
            30.0 to AreaRank.D,
            105.0 to AreaRank.C,
            225.0 to AreaRank.B,
            455.0 to AreaRank.A,
            765.0 to AreaRank.S,
        )
        var before = AreaRank.E
        limits.forEach { (hours, rank) ->
            assertThat(rankAt(h(hours - 0.1))).isEqualTo(before)
            assertThat(rankAt(h(hours) - 1)).isEqualTo(before)
            assertThat(rankAt(h(hours))).isEqualTo(rank)
            before = rank
        }
    }

    @Test
    fun `los tramos coinciden con los niveles de la especificacion`() {
        val expected = mapOf(
            1 to AreaRank.E, 3 to AreaRank.E,
            4 to AreaRank.D, 6 to AreaRank.D,
            7 to AreaRank.C, 9 to AreaRank.C,
            10 to AreaRank.B, 13 to AreaRank.B,
            14 to AreaRank.A, 17 to AreaRank.A,
            18 to AreaRank.S, 19 to AreaRank.S,
        )
        expected.forEach { (level, rank) ->
            assertThat(areaRank(level, LevelCurve.AREA.minutesToReach(level))).isEqualTo(rank)
        }
    }

    @Test
    fun `los limites de horas son los primeros minutos de cada tramo de nivel`() {
        assertThat(LevelCurve.AREA.minutesToReach(4)).isEqualTo(h(30.0))
        assertThat(LevelCurve.AREA.minutesToReach(7)).isEqualTo(h(105.0))
        assertThat(LevelCurve.AREA.minutesToReach(10)).isEqualTo(h(225.0))
        assertThat(LevelCurve.AREA.minutesToReach(14)).isEqualTo(h(455.0))
        assertThat(LevelCurve.AREA.minutesToReach(18)).isEqualTo(h(765.0))
    }

    @Test
    fun `DOMINIO desde 1000 h exactas manda sobre la letra`() {
        assertThat(rankAt(MASTERY_MINUTES - 1)).isEqualTo(AreaRank.S)
        assertThat(rankAt(MASTERY_MINUTES)).isEqualTo(AreaRank.DOMINIO)
        assertThat(rankAt(MASTERY_MINUTES + 5_000)).isEqualTo(AreaRank.DOMINIO)
        // Los minutos deciden el DOMINIO aunque el nivel diga otra cosa.
        assertThat(areaRank(1, MASTERY_MINUTES)).isEqualTo(AreaRank.DOMINIO)
    }

    @Test
    fun `valores imposibles son un error del programador`() {
        assertThrows(IllegalArgumentException::class.java) { areaRank(0, 0) }
        assertThrows(IllegalArgumentException::class.java) { areaRank(1, -1) }
    }
}
