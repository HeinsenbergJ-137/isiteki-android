package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.FutureSelf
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
}
