package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertThrows
import org.junit.Test

class TimeRulesTest {

    private fun log(date: LocalDate, minutes: Int, area: Area = Area.BODY, id: String = "h") =
        HabitLog(habitId = id, localDate = date, minutes = minutes, areaAtLog = area)

    private fun area(hours: Double) = levelFor((hours * 60).toLong(), LevelCurve.AREA)

    // ---- Niveles de área en los límites (Fase 3, §1.8) ----

    @Test
    fun `0 h es nivel 1 sin progreso`() {
        val info = area(0.0)
        assertThat(info.level).isEqualTo(1)
        assertThat(info.progress).isEqualTo(0f)
        assertThat(info.minutesToNext).isEqualTo(300)
    }

    @Test
    fun `4,99 h sigue en nivel 1 y 5 h sube al 2`() {
        assertThat(levelFor(299, LevelCurve.AREA).level).isEqualTo(1)
        assertThat(levelFor(300, LevelCurve.AREA).level).isEqualTo(2)
    }

    @Test
    fun `14,99 h sigue en nivel 2 y 15 h sube al 3`() {
        assertThat(levelFor(899, LevelCurve.AREA).level).isEqualTo(2)
        assertThat(levelFor(900, LevelCurve.AREA).level).isEqualTo(3)
    }

    @Test
    fun `la curva de area sigue 2,5 h por L por L menos 1`() {
        assertThat(LevelCurve.AREA.minutesToReach(4)).isEqualTo(30 * 60)
        assertThat(LevelCurve.AREA.minutesToReach(5)).isEqualTo(50 * 60)
    }

    @Test
    fun `la curva global es 4 veces la de area`() {
        assertThat(LevelCurve.GLOBAL.minutesToReach(2)).isEqualTo(20 * 60)
        assertThat(levelFor(1_199, LevelCurve.GLOBAL).level).isEqualTo(1)
        assertThat(levelFor(1_200, LevelCurve.GLOBAL).level).isEqualTo(2)
    }

    @Test
    fun `1000 h en un area es dominio y en la curva global no`() {
        assertThat(levelFor(MASTERY_MINUTES - 1, LevelCurve.AREA).isMastery).isFalse()
        assertThat(levelFor(MASTERY_MINUTES, LevelCurve.AREA).isMastery).isTrue()
        assertThat(levelFor(MASTERY_MINUTES, LevelCurve.GLOBAL).isMastery).isFalse()
    }

    @Test
    fun `tiempo negativo no es valido`() {
        assertThrows(IllegalArgumentException::class.java) { levelFor(-1, LevelCurve.AREA) }
    }

    // ---- Minutos congelados ----

    @Test
    fun `cambiar los minutos de un habito no cambia los registros antiguos`() {
        val before = habit(minutes = 30)
        val old = logOf(before, dec(1))
        val after = before.copy(habit = before.habit.copy(minutes = 60))
        val new = logOf(after, dec(2))

        assertThat(totalMinutes(listOf(old, new))).isEqualTo(90)
        assertThat(habitMinutes(after.habit.minutes, old)).isEqualTo(30)
        assertThat(habitMinutes(after.habit.minutes, null)).isEqualTo(60)
    }

    @Test
    fun `el area de las horas es la congelada en el registro`() {
        val logs = listOf(log(dec(1), 60, Area.MIND), log(dec(2), 30, Area.BODY), log(dec(3), 15, Area.MIND))
        assertThat(minutesByArea(logs)).containsExactly(Area.MIND, 75L, Area.BODY, 30L, Area.CAREER, 0L, Area.FAMILY, 0L)
    }

    @Test
    fun `los registros futuros no suman horas hasta su dia - D-011`() {
        val logs = listOf(log(dec(1), 240), log(dec(2), 30), log(dec(6), 30))
        assertThat(areaLevels(logs, today = dec(5))[Area.BODY]!!.level).isEqualTo(1)
        assertThat(areaLevels(logs, today = dec(6))[Area.BODY]!!.level).isEqualTo(2)
        assertThat(globalLevel(logs, today = dec(5)).totalMinutes).isEqualTo(270)
    }

    @Test
    fun `minutos de un dia`() {
        val logs = listOf(log(dec(1), 45), log(dec(1), 40, id = "b"), log(dec(2), 10))
        assertThat(minutesOn(logs, dec(1))).isEqualTo(85)
    }

    @Test
    fun `minutos validos de 5 a 240 en pasos de 5`() {
        assertThat(isValidHabitMinutes(5)).isTrue()
        assertThat(isValidHabitMinutes(240)).isTrue()
        assertThat(isValidHabitMinutes(0)).isFalse()
        assertThat(isValidHabitMinutes(7)).isFalse()
        assertThat(isValidHabitMinutes(245)).isFalse()
    }

    // ---- Textos ----

    @Test
    fun `horas acumuladas redondean al mas cercano`() {
        assertThat(formatHours(0)).isEqualTo("0 h")
        assertThat(formatHours(5)).isEqualTo("0,1 h") // el primer hábito de 5 min no es «0 h»
        assertThat(formatHours(150)).isEqualTo("2,5 h")
        assertThat(formatHours(59)).isEqualTo("1 h")
        assertThat(formatHours(120)).isEqualTo("2 h")
        assertThat(formatHours(569)).isEqualTo("9,5 h")
        assertThat(formatHours(570)).isEqualTo("10 h")
        assertThat(formatHours(10 * 60 + 55)).isEqualTo("11 h")
        assertThat(formatHours(42 * 60 + 29)).isEqualTo("42 h")
    }

    @Test
    fun `horas hechas redondean hacia abajo`() {
        assertThat(formatHoursDone(0)).isEqualTo("0 h")
        assertThat(formatHoursDone(5)).isEqualTo("0 h")
        assertThat(formatHoursDone(59)).isEqualTo("0,9 h")
        assertThat(formatHoursDone(150)).isEqualTo("2,5 h")
        assertThat(formatHoursDone(599)).isEqualTo("9,9 h")
        assertThat(formatHoursDone(600)).isEqualTo("10 h")
        assertThat(formatHoursDone(20 * 60 + 35)).isEqualTo("20 h")
        assertThat(formatHoursDone(42 * 60 + 59)).isEqualTo("42 h")
    }

    @Test
    fun `horas que faltan redondean hacia arriba`() {
        assertThat(formatHoursLeft(1)).isEqualTo("0,1 h")
        assertThat(formatHoursLeft(61)).isEqualTo("1,1 h")
        assertThat(formatHoursLeft(7 * 60 + 1)).isEqualTo("7,1 h")
        assertThat(formatHoursLeft(10 * 60 + 1)).isEqualTo("11 h")
    }

    @Test
    fun `duraciones cortas`() {
        assertThat(formatDuration(45)).isEqualTo("45 min")
        assertThat(formatDuration(120)).isEqualTo("2 h")
        assertThat(formatDuration(85)).isEqualTo("1 h 25 min")
    }

    @Test
    fun `textos de progreso de area y global`() {
        assertThat(areaProgressText(Area.BODY, area(42.0))).isEqualTo("Cuerpo 42 h · nivel 4 · te faltan 8 h para el 5")
        assertThat(areaProgressText(Area.MIND, area(1_000.0))).isEqualTo("Mente 1000 h · DOMINIO")
        assertThat(globalProgressText(levelFor(554 * 60, LevelCurve.GLOBAL))).isEqualTo("Nivel 7 · te faltan 6 h para el 8")
    }

    @Test
    fun `mensaje al cumplir`() {
        assertThat(completionMessage(45, Area.BODY)).isEqualTo("+45 min a Cuerpo. Esto se queda.")
    }
}
