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
// (D-011: no dan XP hasta su día).
class ProgressTest {

    private val health = habit(id = "h", area = Area.HEALTH, type = HabitType.NON_NEGOTIABLE)
    private val time = habit(id = "t", area = Area.TIME, type = HabitType.ASPIRATIONAL)

    @Test
    fun `earnedLogs incluye hoy y excluye el futuro`() {
        val logs = listOf(logOf(health, dec(6)), logOf(health, dec(7)), logOf(health, dec(8)))
        assertThat(earnedLogs(logs, today = dec(7)).map { it.localDate }).containsExactly(dec(6), dec(7))
        assertThat(earnedLogs(emptyList(), today = dec(7))).isEmpty()
    }

    @Test
    fun `un registro de mañana no da xp ni nivel de area hasta su dia`() {
        val logs = listOf(logOf(health, dec(7)), logOf(time, dec(8)))
        val now = computeProgress(listOf(health, time), logs, emptyList(), today = dec(7))
        assertThat(now.totalXp).isEqualTo(20)
        assertThat(now.areas.getValue(Area.TIME).xpIntoLevel).isEqualTo(0)
        assertThat(now.areas.getValue(Area.HEALTH).xpIntoLevel).isEqualTo(20)
    }

    @Test
    fun `el reloj que retrocede oculta la xp futura y al volver a su dia la cuenta`() {
        // Se marcó el día 8 y el reloj volvió al 7 (cambio de zona o de hora manual).
        val logs = listOf(logOf(health, dec(6)), logOf(health, dec(8)))
        val back = computeProgress(listOf(health), logs, emptyList(), today = dec(7))
        assertThat(back.totalXp).isEqualTo(20)
        assertThat(back.global).isEqualTo(levelFromXp(20))
        assertThat(back.streak.statuses).doesNotContainKey(dec(8))

        val arrived = computeProgress(listOf(health), logs, emptyList(), today = dec(8))
        assertThat(arrived.totalXp).isEqualTo(40)
        assertThat(arrived.areas.getValue(Area.HEALTH).xpIntoLevel).isEqualTo(40)
    }

    @Test
    fun `solo registros futuros es como no tener ninguno`() {
        val p = computeProgress(listOf(health), listOf(logOf(health, dec(8))), emptyList(), today = dec(7))
        assertThat(p.totalXp).isEqualTo(0)
        assertThat(p.global).isEqualTo(LevelInfo(level = 1, xpIntoLevel = 0, xpForNext = 100))
        assertThat(p.streak.current).isEqualTo(0)
    }

    @Test
    fun `un registro de año nuevo visto el 31 de diciembre no cuenta`() {
        val dec31 = LocalDate(2026, 12, 31)
        val jan1 = LocalDate(2027, 1, 1)
        val logs = listOf(logOf(health, dec31), logOf(health, jan1))
        assertThat(computeProgress(listOf(health), logs, emptyList(), today = dec31).totalXp).isEqualTo(20)
        assertThat(computeProgress(listOf(health), logs, emptyList(), today = jan1).totalXp).isEqualTo(40)
    }

    @Test
    fun `sin habitos, registros ni revisiones todo empieza en nivel 1`() {
        val p = computeProgress(emptyList(), emptyList(), emptyList(), today = dec(7))
        assertThat(p.totalXp).isEqualTo(0)
        assertThat(p.global).isEqualTo(LevelInfo(level = 1, xpIntoLevel = 0, xpForNext = 100))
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
    fun `un registro hecho antes de archivar el mismo dia del alta conserva su xp y su racha`() {
        val gone = habit(id = "g", createdOn = dec(7), archivedOn = dec(7))
        val p = computeProgress(listOf(gone), listOf(logOf(gone, dec(7))), emptyList(), today = dec(8))
        assertThat(p.totalXp).isEqualTo(20)
        assertThat(p.statusOf(dec(7))).isEqualTo(DayStatus.DONE)
        assertThat(p.statusOf(dec(8))).isEqualTo(DayStatus.NEUTRAL) // ya no hay nada programado
        assertThat(p.streak.current).isEqualTo(1)
    }
}
