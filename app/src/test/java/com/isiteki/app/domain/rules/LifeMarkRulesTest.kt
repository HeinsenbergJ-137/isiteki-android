package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.LifeMark
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Test

// Fechas marcadas en VIDA (D-039). Nacimiento el sábado 15/6/1995; horizonte de 80 años.
class LifeMarkRulesTest {

    private val birth = LocalDate(1995, 6, 15)

    private fun errors(date: LocalDate, label: String = "Cumpleaños", others: Int = 0, birthDate: LocalDate? = birth) =
        validateLifeMark(date, label, birthDate, 80, others)

    @Test
    fun `la semana de una marca es la de weekOfLife menos 1`() {
        listOf(birth, LocalDate(1995, 6, 18), LocalDate(1995, 6, 19), LocalDate(2026, 12, 11), LocalDate(2027, 3, 12)).forEach {
            assertThat(lifeMarkWeekIndex(birth, it)).isEqualTo(weekOfLife(birth, it) - 1)
        }
        // El nacimiento cae en la primera casilla; el lunes siguiente, en la segunda.
        assertThat(lifeMarkWeekIndex(birth, birth)).isEqualTo(0)
        assertThat(lifeMarkWeekIndex(birth, LocalDate(1995, 6, 19))).isEqualTo(1)
    }

    @Test
    fun `el horizonte va del nacimiento al ultimo dia de la cuadricula`() {
        val end = lifeHorizonEnd(birth, 80)
        // 52 semanas por año: la cuadrícula acaba antes que los 80 años de calendario.
        assertThat(end).isLessThan(birth.plus(80, DateTimeUnit.YEAR))
        assertThat(weekOfLife(birth, end)).isEqualTo(totalLifeWeeks(80))
        assertThat(weekOfLife(birth, end.plus(1, DateTimeUnit.DAY))).isEqualTo(totalLifeWeeks(80) + 1)
        assertThat(errors(birth)).isEmpty()
        assertThat(errors(end)).isEmpty()
        assertThat(errors(LocalDate(1995, 6, 14))).containsExactly(LifeMarkError.OUT_OF_HORIZON)
        assertThat(errors(end.plus(1, DateTimeUnit.DAY))).containsExactly(LifeMarkError.OUT_OF_HORIZON)
    }

    @Test
    fun `fechas pasadas y futuras valen`() {
        assertThat(errors(LocalDate(2001, 1, 1))).isEmpty()
        assertThat(errors(LocalDate(2040, 5, 1))).isEmpty()
    }

    @Test
    fun `sin nacimiento no se marca`() {
        assertThat(errors(LocalDate(2027, 3, 12), birthDate = null)).containsExactly(LifeMarkError.NO_BIRTH)
    }

    @Test
    fun `la etiqueta se recorta, no puede quedar vacia y tiene como mucho 30 grafemas`() {
        assertThat(errors(birth, "   ")).containsExactly(LifeMarkError.EMPTY_LABEL)
        assertThat(errors(birth, "")).containsExactly(LifeMarkError.EMPTY_LABEL)
        assertThat(errors(birth, "  ${"a".repeat(30)}  ")).isEmpty()
        assertThat(errors(birth, "a".repeat(31))).containsExactly(LifeMarkError.LABEL_TOO_LONG)
        // Un emoji es un grafema.
        assertThat(errors(birth, "🎂".repeat(30))).isEmpty()
        assertThat(lifeMarkLabelInput("a".repeat(40))).hasLength(30)
        assertThat(lifeMarkLabelInput("Cumple\nmamá")).isEqualTo("Cumple mamá")
    }

    @Test
    fun `como mucho 100 marcas por perfil`() {
        assertThat(errors(birth, others = 99)).isEmpty()
        assertThat(errors(birth, others = 100)).containsExactly(LifeMarkError.TOO_MANY)
    }

    @Test
    fun `varias marcas en la misma semana van juntas y por fecha`() {
        val marks = listOf(
            LifeMark("b", LocalDate(2027, 3, 14), "Viaje"),
            LifeMark("a", LocalDate(2027, 3, 12), "Cumpleaños de mamá"),
            LifeMark("c", LocalDate(2027, 3, 15), "Lunes"),
            LifeMark("x", LocalDate(1990, 1, 1), "Antes de nacer"),
        )
        val byWeek = lifeMarksByWeek(marks, birth, 80)
        val week = lifeMarkWeekIndex(birth, LocalDate(2027, 3, 12))
        assertThat(byWeek.getValue(week).map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(byWeek.getValue(week + 1).map { it.id }).containsExactly("c")
        assertThat(byWeek.values.flatten().map { it.id }).doesNotContain("x")
    }

    @Test
    fun `el primer dia de una semana nunca es anterior al nacimiento`() {
        assertThat(lifeWeekFirstDay(birth, 0)).isEqualTo(birth)
        assertThat(lifeWeekFirstDay(birth, 1)).isEqualTo(LocalDate(1995, 6, 19))
    }
}
