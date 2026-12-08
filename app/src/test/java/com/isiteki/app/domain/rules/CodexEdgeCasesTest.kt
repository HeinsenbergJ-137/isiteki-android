package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.testing.EVERY_DAY
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.WEEKDAYS
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.logOf
import com.isiteki.app.testing.review
import org.junit.Test

/**
 * Casos límite señalados por la auditoría de Codex sobre `docs/plans/fase2-bloque1.md`
 * (observaciones 2, 3, 4 y 5). Cada test nombra el caso tal como se aprobó en D-002..D-005.
 */
class CodexEdgeCasesTest {

    // ---- Obs. 2 · Historial de programación ----

    @Test
    fun `archivar hoy y registrar ayer con la revision abierta`() {
        val h = habit(archivedOn = dec(8)) // archivado el martes 8
        val today = dec(8)

        assertThat(checkLog(h, dec(7), today, reviewedDates = emptySet())).isEqualTo(LogCheck.OK)
        assertThat(checkLog(h, dec(8), today, reviewedDates = emptySet())).isEqualTo(LogCheck.NOT_SCHEDULED)
        // Si la revisión de ayer ya se confirmó, ayer está cerrado.
        assertThat(checkLog(h, dec(7), today, reviewedDates = setOf(dec(7))))
            .isEqualTo(LogCheck.DAY_CLOSED_BY_REVIEW)
    }

    @Test
    fun `archivar no borra el xp ni los dias pasados`() {
        val h = habit(archivedOn = dec(8))
        val logs = listOf(logOf(h, dec(6)), logOf(h, dec(7)))
        val progress = computeProgress(listOf(h), logs, emptyList(), today = dec(9))

        assertThat(progress.totalXp).isEqualTo(40)
        assertThat(isScheduled(h, dec(7))).isTrue()
        // Desde el archivo ya no hay nada programado: el 8 es neutro, no fallado.
        assertThat(progress.statusOf(dec(8))).isEqualTo(DayStatus.NEUTRAL)
        assertThat(progress.streak.current).isEqualTo(2)
    }

    @Test
    fun `cambiar los dias programados no altera rachas pasadas`() {
        // Diario desde el 30/11; el lunes 7 pasa a solo laborables.
        val before = habit(days = EVERY_DAY)
        val after = HabitWithSchedules(
            habit = before.habit,
            schedules = reschedule(before.schedules, "h1", WEEKDAYS, today = dec(7)),
        )
        // Cumplido del 30/11 al 4/12, sáb 5 fallado (escudo), dom 6 fallado (rompe),
        // luego cumplido lun 7 a vie 11.
        val doneDays = listOf(NOV30) + (1..4).map(::dec) + (7..11).map(::dec)
        val logs = doneDays.map { logOf(before, it) }

        // Martes 15: el fin de semana 12-13 ya está cerrado.
        val oldView = computeProgress(listOf(before), logs, emptyList(), today = dec(15))
        val newView = computeProgress(listOf(after), logs, emptyList(), today = dec(15))

        // El pasado (antes del 7) se evalúa igual con ambas versiones.
        for (d in listOf(NOV30) + (1..6).map(::dec)) {
            assertThat(newView.statusOf(d)).isEqualTo(oldView.statusOf(d))
        }
        assertThat(newView.statusOf(dec(5))).isEqualTo(DayStatus.SHIELDED)
        assertThat(newView.statusOf(dec(6))).isEqualTo(DayStatus.MISSED)
        assertThat(newView.streak.best).isEqualTo(5)
        // Con la versión nueva, el fin de semana 12-13 es neutro y la racha sigue viva.
        assertThat(newView.statusOf(dec(12))).isEqualTo(DayStatus.NEUTRAL)
        assertThat(newView.statusOf(dec(13))).isEqualTo(DayStatus.NEUTRAL)
        assertThat(newView.streak.current).isEqualTo(5)
        // Con la versión antigua, ese fin de semana habría gastado escudo y roto la racha.
        assertThat(oldView.streak.current).isEqualTo(0)
    }

    @Test
    fun `reprogramar dos veces el mismo dia deja una sola version`() {
        val h = habit()
        val once = reschedule(h.schedules, "h1", WEEKDAYS, today = dec(7))
        val twice = reschedule(once, "h1", setOf(kotlinx.datetime.DayOfWeek.MONDAY), today = dec(7))
        assertThat(twice.filter { it.effectiveFrom == dec(7) }).hasSize(1)
        assertThat(twice).hasSize(2)
    }

    // ---- Obs. 3 · Ventana de 2 días y cierre atómico ----

    @Test
    fun `revision abierta tras expirar la ventana de 2 dias`() {
        // Se abre el lunes 7 para revisar el domingo 6: la fecha objetivo queda fijada.
        val target = dec(6)
        assertThat(reviewAvailability(target, today = dec(7), profileStart = NOV30, alreadyReviewed = false))
            .isEqualTo(ReviewAvailability.AVAILABLE)
        // La pantalla se queda abierta y se guarda el martes 8: expirada, no se revisa el lunes.
        assertThat(reviewAvailability(target, today = dec(8), profileStart = NOV30, alreadyReviewed = false))
            .isEqualTo(ReviewAvailability.EXPIRED)
        // Y los registros del domingo ya no se pueden corregir.
        assertThat(checkLog(habit(), target, today = dec(8), reviewedDates = emptySet()))
            .isEqualTo(LogCheck.OUT_OF_WINDOW)
    }

    @Test
    fun `cruce de medianoche - la fecha fijada al tocar se revalida`() {
        val h = habit()
        // Toque a las 23:59:59 del lunes 7, guardado a las 00:00:01 del martes 8: el día sigue en
        // ventana (la revisión puede escribirlo), pero Hoy ya no lo acepta (D-014).
        assertThat(checkLog(h, dec(7), today = dec(8), reviewedDates = emptySet())).isEqualTo(LogCheck.OK)
        assertThat(checkTodayLog(h, dec(7), today = dec(8), reviewedDates = emptySet())).isEqualTo(LogCheck.NOT_TODAY)
        // Una fecha fijada el domingo y guardada el martes ya está fuera.
        assertThat(checkLog(h, dec(6), today = dec(8), reviewedDates = emptySet())).isEqualTo(LogCheck.OUT_OF_WINDOW)
        // Nunca se registra el futuro.
        assertThat(checkLog(h, dec(9), today = dec(8), reviewedDates = emptySet())).isEqualTo(LogCheck.FUTURE)
    }

    @Test
    fun `cruce de medianoche - ayer sin registros queda pendiente, no fallado`() {
        val h = habit()
        val logs = (1..6).map { logOf(h, dec(it)) } // racha del 1 al 6, nada el 7

        // Lunes 7 a las 23:59: hoy pendiente.
        val beforeMidnight = computeProgress(listOf(h), logs, emptyList(), today = dec(7))
        assertThat(beforeMidnight.statusOf(dec(7))).isEqualTo(DayStatus.PENDING)
        assertThat(beforeMidnight.streak.current).isEqualTo(6)

        // Martes 8 a las 00:00: el 7 es ayer, abierto hasta la revisión. Sigue pendiente y no gasta escudo.
        val afterMidnight = computeProgress(listOf(h), logs, emptyList(), today = dec(8))
        assertThat(afterMidnight.statusOf(dec(7))).isEqualTo(DayStatus.PENDING)
        assertThat(afterMidnight.streak.current).isEqualTo(6)
        assertThat(afterMidnight.streak.shieldUsedThisWeek).isFalse()

        // Al confirmar la revisión sin registros, el 7 se cierra y gasta el escudo de su semana.
        val reviewed = computeProgress(listOf(h), logs, listOf(review(dec(7))), today = dec(8))
        assertThat(reviewed.statusOf(dec(7))).isEqualTo(DayStatus.SHIELDED)
        assertThat(reviewed.streak.current).isEqualTo(6)
        assertThat(reviewed.streak.shieldUsedThisWeek).isTrue()
    }

    @Test
    fun `cambio de zona horaria hacia atras - el cierre persistido manda`() {
        // Se revisó el lunes 7 desde el martes; el reloj vuelve al lunes 7 por un cambio de zona.
        val h = habit()
        assertThat(isDayOpen(dec(7), today = dec(7), reviewedDates = setOf(dec(7)))).isFalse()
        assertThat(checkLog(h, dec(7), today = dec(7), reviewedDates = setOf(dec(7))))
            .isEqualTo(LogCheck.DAY_CLOSED_BY_REVIEW)
    }

    // ---- Obs. 4 · Escudo imputado al día fallado ----

    @Test
    fun `domingo fallado cerrado el lunes gasta el escudo de la semana anterior`() {
        val h = habit()
        val logs = ((1..5).map(::dec) + NOV30 + dec(7)).map { logOf(h, it) }
        // Lunes 7: la revisión del domingo 6 se confirma sin registros.
        val p = computeProgress(listOf(h), logs, listOf(review(dec(6))), today = dec(7))

        assertThat(p.statusOf(dec(6))).isEqualTo(DayStatus.SHIELDED)
        assertThat(p.streak.current).isEqualTo(7)
        assertThat(p.streak.shieldUsedThisWeek).isFalse() // el escudo de la nueva semana sigue libre
    }

    @Test
    fun `domingo fallado, lunes cumplido y segunda falta en la nueva semana`() {
        val h = habit()
        val done = listOf(NOV30) + (1..5).map(::dec) + dec(7) + dec(9)
        val logs = done.map { logOf(h, it) }
        // Miércoles 9: el domingo 6 y el martes 8 están cerrados y fallados.
        val p = computeProgress(listOf(h), logs, listOf(review(dec(8))), today = dec(9))

        assertThat(p.statusOf(dec(6))).isEqualTo(DayStatus.SHIELDED) // escudo de la semana del 30/11
        assertThat(p.statusOf(dec(8))).isEqualTo(DayStatus.SHIELDED) // escudo de la semana del 7/12
        assertThat(p.streak.current).isEqualTo(8)
        assertThat(p.streak.shieldUsedThisWeek).isTrue()
    }

    @Test
    fun `domingo fallado sin escudo en su semana rompe aunque la nueva semana tenga escudo`() {
        val h = habit()
        // Miércoles 2 fallado gasta el escudo de la semana del 30/11; el domingo 6 ya no tiene.
        val done = listOf(NOV30, dec(1), dec(3), dec(4), dec(5), dec(7))
        val logs = done.map { logOf(h, it) }
        val p = computeProgress(listOf(h), logs, listOf(review(dec(6))), today = dec(7))

        assertThat(p.statusOf(dec(2))).isEqualTo(DayStatus.SHIELDED)
        assertThat(p.statusOf(dec(6))).isEqualTo(DayStatus.MISSED)
        assertThat(p.streak.current).isEqualTo(1)
        assertThat(p.streak.shieldUsedThisWeek).isFalse()
    }

    @Test
    fun `ayer abierto sin registros no gasta escudo hasta cerrarse`() {
        val h = habit()
        val logs = ((1..5).map(::dec) + NOV30).map { logOf(h, it) }
        // Lunes 7 sin revisar el domingo 6: pendiente.
        val p = computeProgress(listOf(h), logs, emptyList(), today = dec(7))
        assertThat(p.statusOf(dec(6))).isEqualTo(DayStatus.PENDING)
        assertThat(p.statusOf(dec(7))).isEqualTo(DayStatus.PENDING)
        assertThat(p.streak.current).isEqualTo(6)
        // Martes 8 sin revisión: el domingo se cerró solo a las 00:00 y gasta el escudo de su semana.
        val p2 = computeProgress(listOf(h), logs, emptyList(), today = dec(8))
        assertThat(p2.statusOf(dec(6))).isEqualTo(DayStatus.SHIELDED)
    }

    @Test
    fun `dia abierto con un registro cuenta de inmediato`() {
        val h = habit()
        val logs = listOf(logOf(h, dec(6)), logOf(h, dec(7)))
        // Martes 8: el lunes 7 sigue abierto (sin revisión), pero ya cuenta.
        val p = computeProgress(listOf(h), logs, emptyList(), today = dec(8))
        assertThat(p.statusOf(dec(7))).isEqualTo(DayStatus.DONE)
        assertThat(p.streak.current).isEqualTo(2)
    }

    @Test
    fun `desmarcar el ultimo habito cumplido del dia recalcula la racha`() {
        val h = habit()
        val withToday = (5..7).map { logOf(h, dec(it)) }
        val marked = computeProgress(listOf(h), withToday, emptyList(), today = dec(7))
        assertThat(marked.streak.current).isEqualTo(3)
        assertThat(marked.statusOf(dec(7))).isEqualTo(DayStatus.DONE)

        val unmarked = computeProgress(listOf(h), withToday.dropLast(1), emptyList(), today = dec(7))
        assertThat(unmarked.streak.current).isEqualTo(2)
        assertThat(unmarked.statusOf(dec(7))).isEqualTo(DayStatus.PENDING)
        assertThat(unmarked.totalXp).isEqualTo(40)
    }

    // ---- Obs. 5 · Cero XP vacía ----

    @Test
    fun `confirmar la revision sin habitos cumplidos no da xp`() {
        val h = habit()
        val p = computeProgress(listOf(h), emptyList(), listOf(review(dec(6), sleep = 7.5f)), today = dec(7))
        assertThat(p.totalXp).isEqualTo(0)
        assertThat(p.global.level).isEqualTo(1)
    }

    @Test
    fun `primer dia sin registros no muestra fallos`() {
        val h = habit(createdOn = dec(7))
        val p = computeProgress(listOf(h), emptyList(), emptyList(), today = dec(7))
        assertThat(p.statusOf(dec(7))).isEqualTo(DayStatus.PENDING)
        assertThat(p.statusOf(dec(6))).isEqualTo(DayStatus.NEUTRAL) // antes del alta
        assertThat(p.streak.current).isEqualTo(0)
    }
}
