package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import org.junit.Test

class CelebrationRulesTest {

    // ---- evidenceLine ----

    @Test
    fun `primer registro del habito`() {
        val h = habit(createdOn = dec(1))
        assertThat(evidenceLine(h, listOf(logOf(h, dec(9))), dec(9))).isEqualTo("Hábito h1 · primera vez.")
    }

    @Test
    fun `dias fijos cuenta los registros del mes hasta hoy`() {
        val h = habit(createdOn = dec(1))
        val logs = (1..9).map { logOf(h, dec(it)) } + logOf(habit(id = "otro"), dec(10))
        // Del 1 al 11: 11 días programados, 9 registros.
        assertThat(evidenceLine(h, logs + logOf(h, dec(11)), dec(11))).isEqualTo("Hábito h1 · 10 de 11 este mes.")
    }

    @Test
    fun `los registros del mes anterior no entran`() {
        val h = habit() // creado el 30-11
        val logs = listOf(logOf(h, com.isiteki.app.testing.NOV30), logOf(h, dec(2)), logOf(h, dec(3)))
        assertThat(evidenceLine(h, logs, dec(3))).isEqualTo("Hábito h1 · 2 de 3 este mes.")
    }

    @Test
    fun `habito creado a mitad de mes cuenta desde su alta`() {
        val h = habit(createdOn = dec(15))
        val logs = listOf(logOf(h, dec(15)), logOf(h, dec(16)), logOf(h, dec(18)))
        assertThat(evidenceLine(h, logs, dec(18))).isEqualTo("Hábito h1 · 3 de 4 este mes.")
    }

    @Test
    fun `semanal cuenta la semana con su objetivo`() {
        val h = habit(createdOn = com.isiteki.app.testing.NOV30, timesPerWeek = 2)
        val logs = listOf(logOf(h, dec(1)), logOf(h, dec(3)))
        assertThat(evidenceLine(h, logs, dec(3))).isEqualTo("Hábito h1 · 2 de 2 esta semana.")
        // Las marcas de más no pasan del objetivo.
        assertThat(evidenceLine(h, logs + logOf(h, dec(4)), dec(4))).isEqualTo("Hábito h1 · 2 de 2 esta semana.")
    }

    @Test
    fun `semanal en semana parcial usa el objetivo exigible`() {
        // Alta el jueves 3: 4 días activos, 3 × 4 / 7 → 2.
        val h = habit(createdOn = dec(3), timesPerWeek = 3)
        val logs = listOf(logOf(h, dec(3)), logOf(h, dec(4)))
        assertThat(evidenceLine(h, logs, dec(4))).isEqualTo("Hábito h1 · 2 de 2 esta semana.")
    }

    // ---- Tamaño de la celebración ----

    @Test
    fun `una marca normal suena marca y vibra`() {
        val c = celebrationFor(late = false, firstOfDay = false, completesDay = false, soundOn = true)
        assertThat(c.sound).isEqualTo(CelebrationSound.MARK)
        assertThat(c.vibrate).isTrue()
        assertThat(c.dayCounts).isFalse()
        assertThat(c.fullDay).isFalse()
    }

    @Test
    fun `el primer habito del dia suena dia que cuenta`() {
        val c = celebrationFor(late = false, firstOfDay = true, completesDay = false, soundOn = true)
        assertThat(c.sound).isEqualTo(CelebrationSound.DAY_COUNTS)
        assertThat(c.dayCounts).isTrue()
    }

    @Test
    fun `completar el dia manda sobre el primero del dia`() {
        val c = celebrationFor(late = false, firstOfDay = true, completesDay = true, soundOn = true)
        assertThat(c.sound).isEqualTo(CelebrationSound.FULL_DAY)
        assertThat(c.dayCounts).isTrue()
        assertThat(c.fullDay).isTrue()
    }

    @Test
    fun `tarde no suena ni vibra ni celebra el dia`() {
        val c = celebrationFor(late = true, firstOfDay = true, completesDay = true, soundOn = true)
        assertThat(c).isEqualTo(Celebration(late = true, dayCounts = false, fullDay = false, sound = null))
        assertThat(c.vibrate).isFalse()
    }

    @Test
    fun `sin sonido vibra igual`() {
        val c = celebrationFor(late = false, firstOfDay = false, completesDay = true, soundOn = false)
        assertThat(c.sound).isNull()
        assertThat(c.vibrate).isTrue()
        assertThat(c.fullDay).isTrue()
    }

    @Test
    fun `marca tardia por pestana o por fecha`() {
        assertThat(isLateMark(dec(6), dec(7), fromYesterdayTab = false)).isTrue()
        assertThat(isLateMark(dec(7), dec(7), fromYesterdayTab = true)).isTrue()
        assertThat(isLateMark(dec(7), dec(7), fromYesterdayTab = false)).isFalse()
    }

    @Test
    fun `primer registro del dia`() {
        val a = habit("a")
        val b = habit("b")
        assertThat(isFirstOfDay(listOf(logOf(a, dec(7)), logOf(b, dec(6))), dec(7))).isTrue()
        assertThat(isFirstOfDay(listOf(logOf(a, dec(7)), logOf(b, dec(7))), dec(7))).isFalse()
    }

    @Test
    fun `linea de la ventana de sistema`() {
        val h = habit(createdOn = dec(1))
        val logs = listOf(logOf(h, dec(6)), logOf(h, dec(7)))
        val full = celebrationFor(late = false, firstOfDay = true, completesDay = true, soundOn = true)
        assertThat(celebrationLine(full, h, logs, dec(7))).isEqualTo("Día completo. +30 min.")
        val small = celebrationFor(late = false, firstOfDay = false, completesDay = false, soundOn = true)
        assertThat(celebrationLine(small, h, logs, dec(7))).isEqualTo("Hábito h1 · 2 de 7 este mes.")
        val late = celebrationFor(late = true, firstOfDay = false, completesDay = false, soundOn = true)
        assertThat(celebrationLine(late, h, logs, dec(7))).isNull()
    }

    @Test
    fun `dia completo con horas y minutos`() {
        assertThat(fullDayMessage(225)).isEqualTo("Día completo. +3 h 45 min.")
    }

    @Test
    fun `la celebracion grande suena con hito salvo en silencio y vibra en 3 pulsos`() {
        assertThat(milestoneSound(soundOn = true)).isEqualTo(CelebrationSound.MILESTONE)
        assertThat(milestoneSound(soundOn = false)).isNull()
        assertThat(MILESTONE_VIBRATION_MS).containsExactly(40L, 60L, 40L, 60L, 120L).inOrder()
    }
}
