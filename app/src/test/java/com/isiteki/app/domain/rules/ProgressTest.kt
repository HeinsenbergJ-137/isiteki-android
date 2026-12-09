package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import kotlinx.datetime.LocalDate
import org.junit.Test

// Progreso combinado: datos vacíos, archivo el día del alta y registros con fecha futura
// (D-011: no dan horas hasta su día).
class ProgressTest {

    private val health = habit(id = "h", area = Area.BODY, type = HabitType.NON_NEGOTIABLE)
    private val time = habit(id = "t", area = Area.MIND, type = HabitType.ASPIRATIONAL)

    @Test
    fun `un dia solo con habitos semanales sin registro es neutro y no rompe la racha`() {
        // «Llamar a mamá, 1 vez por semana» como único hábito; cumplido el lunes 7.
        val weekly = habit(id = "w", createdOn = dec(7), timesPerWeek = 1)
        val reviews = listOf(com.isiteki.app.testing.review(dec(8)), com.isiteki.app.testing.review(dec(9)))
        val p = computeProgress(listOf(weekly), listOf(logOf(weekly, dec(7))), reviews, today = dec(10))
        assertThat(p.statusOf(dec(8))).isEqualTo(DayStatus.NEUTRAL)
        assertThat(p.statusOf(dec(9))).isEqualTo(DayStatus.NEUTRAL)
        assertThat(p.streak.current).isEqualTo(1)
        assertThat(p.streak.shieldUsedThisWeek).isFalse()
    }

    @Test
    fun `earnedLogs incluye hoy y excluye el futuro`() {
        val logs = listOf(logOf(health, dec(6)), logOf(health, dec(7)), logOf(health, dec(8)))
        assertThat(earnedLogs(logs, today = dec(7)).map { it.localDate }).containsExactly(dec(6), dec(7))
        assertThat(earnedLogs(emptyList(), today = dec(7))).isEmpty()
    }

    @Test
    fun `un registro de mañana no da horas ni nivel de area hasta su dia`() {
        val logs = listOf(logOf(health, dec(7)), logOf(time, dec(8)))
        val now = computeProgress(listOf(health, time), logs, emptyList(), today = dec(7))
        assertThat(now.totalMinutes).isEqualTo(30)
        assertThat(now.areas.getValue(Area.MIND).totalMinutes).isEqualTo(0)
        assertThat(now.areas.getValue(Area.BODY).totalMinutes).isEqualTo(30)
    }

    @Test
    fun `el reloj que retrocede oculta las horas futuras y al volver a su dia la cuenta`() {
        // Se marcó el día 8 y el reloj volvió al 7 (cambio de zona o de hora manual).
        val logs = listOf(logOf(health, dec(6)), logOf(health, dec(8)))
        val back = computeProgress(listOf(health), logs, emptyList(), today = dec(7))
        assertThat(back.totalMinutes).isEqualTo(30)
        assertThat(back.global).isEqualTo(levelFor(30, LevelCurve.GLOBAL))
        assertThat(back.streak.statuses).doesNotContainKey(dec(8))

        val arrived = computeProgress(listOf(health), logs, emptyList(), today = dec(8))
        assertThat(arrived.totalMinutes).isEqualTo(60)
        assertThat(arrived.areas.getValue(Area.BODY).totalMinutes).isEqualTo(60)
    }

    @Test
    fun `solo registros futuros es como no tener ninguno`() {
        val p = computeProgress(listOf(health), listOf(logOf(health, dec(8))), emptyList(), today = dec(7))
        assertThat(p.totalMinutes).isEqualTo(0)
        assertThat(p.global).isEqualTo(levelFor(0, LevelCurve.GLOBAL))
        assertThat(p.streak.current).isEqualTo(0)
    }

    @Test
    fun `un registro de año nuevo visto el 31 de diciembre no cuenta`() {
        val dec31 = LocalDate(2026, 12, 31)
        val jan1 = LocalDate(2027, 1, 1)
        val logs = listOf(logOf(health, dec31), logOf(health, jan1))
        assertThat(computeProgress(listOf(health), logs, emptyList(), today = dec31).totalMinutes).isEqualTo(30)
        assertThat(computeProgress(listOf(health), logs, emptyList(), today = jan1).totalMinutes).isEqualTo(60)
    }

    @Test
    fun `sin habitos, registros ni revisiones todo empieza en nivel 1`() {
        val p = computeProgress(emptyList(), emptyList(), emptyList(), today = dec(7))
        assertThat(p.totalMinutes).isEqualTo(0)
        assertThat(p.global).isEqualTo(levelFor(0, LevelCurve.GLOBAL))
        assertThat(p.areas.keys).containsExactlyElementsIn(Area.entries)
        assertThat(p.areas.values.map { it.level }.toSet()).containsExactly(1)
        assertThat(p.streak.current).isEqualTo(0)
        assertThat(p.streak.shieldAvailable).isTrue()
        assertThat(p.statusOf(dec(7))).isEqualTo(DayStatus.NEUTRAL)
        assertThat(p.statusOf(dec(6))).isEqualTo(DayStatus.NEUTRAL)
    }

    @Test
    fun `un habito archivado el mismo dia del alta nunca esta programado ni falla`() {
        val gone = habit(id = "g", createdOn = dec(7), archivedOn = dec(7))
        assertThat(isScheduled(gone, dec(7))).isFalse()
        assertThat(isScheduled(gone, dec(8))).isFalse()

        val p = computeProgress(listOf(gone), emptyList(), emptyList(), today = dec(10))
        assertThat(p.statusOf(dec(7))).isEqualTo(DayStatus.NEUTRAL)
        assertThat(p.statusOf(dec(8))).isEqualTo(DayStatus.NEUTRAL)
        assertThat(p.streak.current).isEqualTo(0)
    }

    @Test
    fun `un registro hecho antes de archivar el mismo dia del alta conserva sus horas y su racha`() {
        val gone = habit(id = "g", createdOn = dec(7), archivedOn = dec(7))
        val p = computeProgress(listOf(gone), listOf(logOf(gone, dec(7))), emptyList(), today = dec(8))
        assertThat(p.totalMinutes).isEqualTo(30)
        assertThat(p.statusOf(dec(7))).isEqualTo(DayStatus.DONE)
        assertThat(p.statusOf(dec(8))).isEqualTo(DayStatus.NEUTRAL) // ya no hay nada programado
        assertThat(p.streak.current).isEqualTo(1)
    }
}
