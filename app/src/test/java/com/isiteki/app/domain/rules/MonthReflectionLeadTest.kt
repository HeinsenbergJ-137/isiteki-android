package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.MonthReflection
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Test

// Reflexión del mes y hábito protagonista (D-039). Diciembre de 2026; el 1/1/2027 es viernes.
class MonthReflectionLeadTest {

    private val dec2026 = YearMonth(2026, 12)
    private val jan2027 = YearMonth(2027, 1)
    private val train = habit("h1")
    private val read = habit("h2")

    private fun keep(item: HabitWithSchedules) = MonthHabitChoice(item.habit.id, keep = true, draft = draftOf(item, dec(26)))

    private fun prep(month: YearMonth, reflection: MonthReflection? = null, lead: String? = null) =
        MonthPrep(month, mantra = null, goals = emptyList(), habits = listOf(keep(train), keep(read)), reflection = reflection, lead = lead)

    // ---- Reflexión ----

    @Test
    fun `cada valor va de 1 a 10 y puede faltar`() {
        assertThat(isValidReflection(MonthReflection(focus = 0))).isFalse()
        assertThat(isValidReflection(MonthReflection(focus = 1))).isTrue()
        assertThat(isValidReflection(MonthReflection(energy = 10))).isTrue()
        assertThat(isValidReflection(MonthReflection(progress = 11))).isFalse()
        assertThat(isValidReflection(MonthReflection())).isTrue()
        assertThat(isValidReflection(null)).isTrue()
        assertThat(isValidReflection(MonthReflection(7, null, 8))).isTrue()
    }

    @Test
    fun `LISTO rechaza un valor fuera de 1 a 10`() {
        val errors = { r: MonthReflection -> validateMonthPrep(prep(jan2027, r), listOf(train, read), dec(26), null) }
        assertThat(errors(MonthReflection(focus = 0))).containsExactly(MonthPrepError.REFLECTION_OUT_OF_RANGE)
        assertThat(errors(MonthReflection(energy = 11))).containsExactly(MonthPrepError.REFLECTION_OUT_OF_RANGE)
        assertThat(errors(MonthReflection(1, 10, null))).isEmpty()
    }

    @Test
    fun `la reflexion es del mes que se cierra y solo al preparar el siguiente`() {
        assertThat(reflectionMonth(jan2027, dec(25))).isEqualTo(dec2026)
        assertThat(reflectionMonth(jan2027, dec(31))).isEqualTo(dec2026)
        // Fuera de la ventana no hay mes que cerrar.
        assertThat(reflectionMonth(jan2027, dec(24))).isNull()
        assertThat(reflectionMonth(dec2026, dec(15))).isNull()
        // Preparar el mes en curso (del 1 al 7) no ofrece reflexión.
        assertThat(reflectionMonth(jan2027, LocalDate(2027, 1, 3))).isNull()
        assertThat(reflectionMonth(dec2026, dec(5))).isNull()
    }

    @Test
    fun `preparar el mes en curso con reflexion no se guarda y sin ella si`() {
        val today = LocalDate(2027, 1, 3)
        assertThat(validateMonthPrep(prep(jan2027, MonthReflection(focus = 7)), listOf(train, read), today, null))
            .containsExactly(MonthPrepError.REFLECTION_NOT_ALLOWED)
        assertThat(validateMonthPrep(prep(jan2027, MonthReflection()), listOf(train, read), today, null)).isEmpty()
        assertThat(validateMonthPrep(prep(jan2027), listOf(train, read), today, null)).isEmpty()
    }

    @Test
    fun `una reflexion vacia es lo mismo que saltarla`() {
        assertThat(planWithReflection(null, dec2026, MonthReflection()).reflection).isNull()
        assertThat(planWithReflection(MonthPlan(dec2026, mantra = "Calma"), dec2026, MonthReflection(focus = 7)))
            .isEqualTo(MonthPlan(dec2026, mantra = "Calma", reflection = MonthReflection(focus = 7)))
    }

    @Test
    fun `la linea de Mes muestra los tres valores y un guion si falta uno`() {
        assertThat(reflectionLine(MonthReflection(7, 5, 8))).isEqualTo("[FOCO 7 · ENERGÍA 5 · AVANCE 8]")
        assertThat(reflectionLine(MonthReflection(focus = 7))).isEqualTo("[FOCO 7 · ENERGÍA — · AVANCE —]")
        assertThat(reflectionLine(MonthReflection())).isNull()
        assertThat(reflectionLine(null)).isNull()
    }

    @Test
    fun `preparar el mes conserva su reflexion y el formulario se abre con la del mes que se cierra`() {
        val stored = MonthPlan(jan2027, reflection = MonthReflection(focus = 3))
        assertThat(preparedPlan(stored, prep(jan2027), 9L).reflection).isEqualTo(MonthReflection(focus = 3))
        val ending = MonthPlan(dec2026, reflection = MonthReflection(7, 5, 8))
        val draft = monthPrepDraft(jan2027, listOf(train, read), null, dec(26), null, ending)
        assertThat(draft?.reflection).isEqualTo(MonthReflection(7, 5, 8))
        // Del 1 al 7 no hay reflexión que abrir.
        assertThat(monthPrepDraft(jan2027, listOf(train, read), null, LocalDate(2027, 1, 3), null, ending)?.reflection).isNull()
    }

    @Test
    fun `un reintento de LISTO con la reflexion ya guardada es RETRY y con otra es STALE`() {
        val sent = prep(jan2027, MonthReflection(7, 5, 8)).copy(openedPreparedAt = null)
        val stored = preparedPlan(null, sent, 100L)
        val noChanges = MonthPlanChanges(dec(26), emptyList(), emptyList(), emptyList())
        val ending = MonthPlan(dec2026, reflection = MonthReflection(7, 5, 8))
        assertThat(prepVersionCheck(sent, stored, noChanges, listOf(train, read), ending)).isEqualTo(PrepVersion.RETRY)
        val other = sent.copy(reflection = MonthReflection(7, 5, 9))
        assertThat(prepVersionCheck(other, stored, noChanges, listOf(train, read), ending)).isEqualTo(PrepVersion.STALE)
        // Saltada: no hace falta reflexión guardada.
        assertThat(
            prepVersionCheck(sent.copy(reflection = null), stored, noChanges, listOf(train, read), null),
        ).isEqualTo(PrepVersion.RETRY)
    }

    // ---- Protagonista ----

    @Test
    fun `elegir y quitar el protagonista`() {
        val chosen = planWithLead(null, dec2026, "h1")
        assertThat(chosen).isEqualTo(MonthPlan(dec2026, leadHabitId = "h1"))
        assertThat(leadHabitOn(listOf(chosen), listOf(train, read), dec(10))).isEqualTo("h1")
        val removed = planWithLead(chosen, dec2026, null)
        assertThat(leadHabitOn(listOf(removed), listOf(train, read), dec(10))).isNull()
        // Elegir no toca mantra ni objetivos.
        assertThat(planWithLead(MonthPlan(dec2026, mantra = "Calma"), dec2026, "h2").mantra).isEqualTo("Calma")
    }

    @Test
    fun `un mes sin plan no tiene protagonista y el de un mes no vale en otro`() {
        assertThat(leadHabitOn(emptyList(), listOf(train), dec(10))).isNull()
        val plans = listOf(MonthPlan(dec2026, leadHabitId = "h1"))
        assertThat(leadHabitOn(plans, listOf(train), LocalDate(2027, 1, 2))).isNull()
        // Un id que no es de ningún hábito tampoco.
        assertThat(leadHabitOn(listOf(MonthPlan(dec2026, leadHabitId = "h9")), listOf(train), dec(10))).isNull()
    }

    @Test
    fun `un protagonista archivado a mitad de mes queda vacio desde ese dia sin reescribir los anteriores`() {
        val archived = habit("h1", archivedOn = dec(15))
        val plans = listOf(MonthPlan(dec2026, leadHabitId = "h1"))
        assertThat(leadHabitOn(plans, listOf(archived), dec(14))).isEqualTo("h1")
        assertThat(leadHabitOn(plans, listOf(archived), dec(15))).isNull()
        assertThat(leadHabitOn(plans, listOf(archived), dec(31))).isNull()
        // Y el plan guardado no cambia.
        assertThat(plans.single().leadHabitId).isEqualTo("h1")
    }

    @Test
    fun `solo se elige un habito que existe algun dia de lo que queda del mes`() {
        assertThat(canLead(train, dec2026, dec(10))).isTrue()
        assertThat(canLead(habit("h3", archivedOn = dec(10)), dec2026, dec(10))).isFalse()
        assertThat(canLead(habit("h3", archivedOn = dec(20)), dec2026, dec(10))).isTrue()
        // Un alta del mes que viene vale para el mes que viene, no para este.
        val future = habit("h4", createdOn = LocalDate(2027, 1, 1))
        assertThat(canLead(future, dec2026, dec(26))).isFalse()
        assertThat(canLead(future, jan2027, dec(26))).isTrue()
        assertThat(leadChoices(listOf(train, future), dec2026, dec(26)).map { it.habit.id }).containsExactly("h1")
    }

    @Test
    fun `en Prepara el mes el protagonista tiene que seguir`() {
        assertThat(validateMonthPrep(prep(jan2027, lead = "h2"), listOf(train, read), dec(26), null)).isEmpty()
        val dropped = prep(jan2027, lead = "h2").let { p ->
            p.copy(
                habits = p.habits.map {
                    if (it.habitId ==
                        "h2"
                    ) {
                        it.copy(keep = false)
                    } else {
                        it
                    }
                },
            )
        }
        assertThat(validateMonthPrep(dropped, listOf(train, read), dec(26), null)).containsExactly(MonthPrepError.UNKNOWN_LEAD)
        assertThat(
            validateMonthPrep(prep(jan2027, lead = "h9"), listOf(train, read), dec(26), null),
        ).containsExactly(MonthPrepError.UNKNOWN_LEAD)
        assertThat(preparedPlan(null, prep(jan2027, lead = "h2"), 1L).leadHabitId).isEqualTo("h2")
    }

    @Test
    fun `el formulario se abre con el protagonista ya elegido si sigue en la lista`() {
        val plan = MonthPlan(jan2027, leadHabitId = "h2")
        assertThat(monthPrepDraft(jan2027, listOf(train, read), plan, dec(26), null)?.lead).isEqualTo("h2")
        val gone = habit("h2", archivedOn = dec(20))
        assertThat(monthPrepDraft(jan2027, listOf(train, gone), plan, dec(26), null)?.lead).isNull()
    }
}
