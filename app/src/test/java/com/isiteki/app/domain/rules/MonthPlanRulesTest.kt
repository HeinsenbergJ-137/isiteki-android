package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthGoal
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.PendingHabitChange
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth
import org.junit.Test

// «Prepara el mes» (D-031). Diciembre de 2026: el 26 es sábado; el 1/1/2027, viernes.
class MonthPlanRulesTest {

    private val dec2026 = YearMonth(2026, 12)
    private val jan2027 = YearMonth(2027, 1)
    private val jan1 = LocalDate(2027, 1, 1)

    private fun draftOf(item: HabitWithSchedules) = draftOf(item, dec(26))

    private fun keep(item: HabitWithSchedules, change: (HabitDraft) -> HabitDraft = { it }) =
        MonthHabitChoice(item.habit.id, keep = true, draft = change(draftOf(item)))

    private fun drop(item: HabitWithSchedules) = MonthHabitChoice(item.habit.id, keep = false, draft = draftOf(item))

    private fun prep(month: YearMonth, vararg choices: MonthHabitChoice, added: List<HabitDraft> = emptyList()) =
        MonthPrep(month, mantra = "Una cosa a la vez.", goals = listOf("API"), habits = choices.toList(), added = added)

    private val reading = HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(setOf(DayOfWeek.MONDAY)))

    // ---- Cuándo se ofrece ----

    @Test
    fun `prepara sale del 25 al 7 si el mes objetivo no esta preparado`() {
        assertThat(prepareMonthOffer(dec(24), emptyList())).isNull()
        assertThat(prepareMonthOffer(dec(25), emptyList())).isEqualTo(jan2027)
        assertThat(prepareMonthOffer(dec(31), emptyList())).isEqualTo(jan2027)
        assertThat(prepareMonthOffer(jan1, emptyList())).isEqualTo(jan2027)
        assertThat(prepareMonthOffer(LocalDate(2027, 1, 7), emptyList())).isEqualTo(jan2027)
        assertThat(prepareMonthOffer(LocalDate(2027, 1, 8), emptyList())).isNull()
        assertThat(prepareMonthOffer(dec(7), emptyList())).isEqualTo(dec2026)
    }

    @Test
    fun `un mes preparado ya no se ofrece pero uno con solo el mantra si`() {
        val onlyMantra = listOf(MonthPlan(jan2027, mantra = "Calma"))
        assertThat(prepareMonthOffer(dec(26), onlyMantra)).isEqualTo(jan2027)
        val prepared = listOf(MonthPlan(jan2027, preparedAtMillis = 1L))
        assertThat(prepareMonthOffer(dec(26), prepared)).isNull()
        assertThat(prepareMonthOffer(LocalDate(2027, 1, 3), prepared)).isNull()
        // Preparar diciembre no apaga el aviso de enero.
        assertThat(prepareMonthOffer(dec(26), listOf(MonthPlan(dec2026, preparedAtMillis = 1L)))).isEqualTo(jan2027)
    }

    @Test
    fun `solo se preparan el mes en curso y el siguiente`() {
        assertThat(monthPlanStart(jan2027, dec(26), null)).isEqualTo(jan1)
        assertThat(monthPlanStart(dec2026, dec(3), null)).isEqualTo(dec(3))
        assertThat(monthPlanStart(YearMonth(2027, 2), dec(26), null)).isNull()
        assertThat(monthPlanStart(YearMonth(2026, 11), dec(3), null)).isNull()
        // Un día ya cerrado por la revisión (reloj que retrocede) nunca recibe cambios (D-003).
        assertThat(monthPlanStart(dec2026, dec(3), lastReviewedDate = dec(3))).isEqualTo(dec(4))
    }

    // ---- Mes siguiente: todo el día 1 ----

    @Test
    fun `preparar el mes siguiente crea, archiva y cambia los dias desde el dia 1`() {
        val train = habit("t", createdOn = dec(1))
        val call = habit("c", createdOn = dec(1))
        val mondays = Cadence.Days(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        val prep = prep(jan2027, keep(train) { it.copy(cadence = mondays) }, drop(call), added = listOf(reading))

        val changes = monthPlanChanges(prep, listOf(train, call), today = dec(26), lastReviewedDate = dec(25))

        assertThat(changes.from).isEqualTo(jan1)
        assertThat(changes.created).containsExactly(NewHabitPlan(reading, jan1))
        assertThat(changes.updated).containsExactly(call.habit.copy(archivedOn = jan1))
        assertThat(changes.schedules).containsExactly(HabitSchedule("t", jan1, mondays))
    }

    @Test
    fun `minutos, hora, area y tipo del mes siguiente quedan pendientes para el dia 1`() {
        val train = habit("t", createdOn = dec(1), minutes = 45)
        val prep = prep(
            jan2027,
            keep(train) { it.copy(name = "Entrenar fuerte", minutes = 60, startTime = LocalTime(7, 0), type = HabitType.ASPIRATIONAL) },
        )

        val changed = monthPlanChanges(prep, listOf(train), dec(26), null).updated.single()

        // El nombre cambia ya; los minutos y la hora siguen igual hasta el día 1.
        assertThat(changed.title).isEqualTo("Entrenar fuerte")
        assertThat(changed.minutes).isEqualTo(45)
        assertThat(changed.startTime).isNull()
        assertThat(changed.type).isEqualTo(HabitType.NON_NEGOTIABLE)
        assertThat(changed.pending).isEqualTo(PendingHabitChange(jan1, Area.BODY, HabitType.ASPIRATIONAL, 60, LocalTime(7, 0)))
        // El pendiente se aplica el día 1, no antes.
        assertThat(applyPendingChange(changed, dec(31))).isEqualTo(changed)
        val applied = applyPendingChange(changed, jan1)
        assertThat(listOf(applied.minutes, applied.startTime, applied.type, applied.pending))
            .containsExactly(60, LocalTime(7, 0), HabitType.ASPIRATIONAL, null).inOrder()
    }

    @Test
    fun `dejarlo todo igual no escribe nada y deshace un pendiente anterior`() {
        val train = habit("t", createdOn = dec(1))
        assertThat(monthPlanChanges(prep(jan2027, keep(train)), listOf(train), dec(26), null).updated).isEmpty()

        val withPending = train.copy(
            habit = train.habit.copy(pending = PendingHabitChange(jan1, Area.BODY, HabitType.NON_NEGOTIABLE, 90, null)),
        )
        val undone = monthPlanChanges(prep(jan2027, keep(withPending) { it.copy(minutes = 30) }), listOf(withPending), dec(27), null)
        assertThat(undone.updated.single().pending).isNull()
    }

    @Test
    fun `un habito nuevo del mes siguiente no toca antes del dia 1`() {
        val train = habit("t", createdOn = dec(1))
        val created = monthPlanChanges(prep(jan2027, keep(train), added = listOf(reading)), listOf(train), dec(26), null).created.single()
        val newHabit = habit("n", createdOn = created.createdOn, days = setOf(DayOfWeek.MONDAY))

        assertThat(isDueOn(newHabit, dec(28))).isFalse() // lunes de diciembre
        assertThat(isDueOn(newHabit, LocalDate(2027, 1, 4))).isTrue() // primer lunes de enero
    }

    @Test
    fun `el pasado no cambia, versiones anteriores, archivo y dias de diciembre intactos`() {
        val train = habit("t", createdOn = dec(1), days = setOf(DayOfWeek.MONDAY))
        val prep = prep(jan2027, keep(train) { it.copy(cadence = Cadence.Days(setOf(DayOfWeek.FRIDAY))) })
        val changes = monthPlanChanges(prep, listOf(train), dec(26), null)
        val after = train.copy(schedules = reschedule(train.schedules, "t", changes.schedules.single().cadence, jan1))

        assertThat(after.schedules.first()).isEqualTo(train.schedules.single())
        assertThat(isDueOn(after, dec(28))).isTrue() // lunes de diciembre: como antes
        assertThat(isDueOn(after, LocalDate(2027, 1, 4))).isFalse() // lunes de enero
        assertThat(isDueOn(after, jan1)).isTrue() // viernes de enero
        // FUERA no toca el archivo que ya valía, ni deja a diciembre sin hábito.
        val archived = monthPlanChanges(prep(jan2027, drop(train), added = listOf(reading)), listOf(train), dec(26), null)
        assertThat(isDueOn(train.copy(habit = archived.updated.single()), dec(28))).isTrue()
    }

    @Test
    fun `diciembre a enero cambia de año y SIGUE deshace un FUERA que aun no vale`() {
        val train = habit("t", createdOn = dec(1))
        assertThat(monthPlanStart(jan2027, dec(31), null)).isEqualTo(LocalDate(2027, 1, 1))
        val out = train.copy(habit = train.habit.copy(archivedOn = jan1))
        val back = monthPlanChanges(prep(jan2027, keep(out)), listOf(out), dec(31), null)
        assertThat(back.updated.single().archivedOn).isNull()
    }

    // ---- Mes en curso: desde hoy ----

    @Test
    fun `preparar el mes en curso vale desde hoy, minutos y hora incluidos`() {
        val train = habit("t", createdOn = NOV1, minutes = 45)
        val call = habit("c", createdOn = NOV1)
        val prep = prep(
            dec2026,
            keep(train) { it.copy(minutes = 60, startTime = LocalTime(7, 0), cadence = Cadence.TimesPerWeek(3)) },
            drop(call),
            added = listOf(reading),
        )

        val changes = monthPlanChanges(prep, listOf(train, call), today = dec(3), lastReviewedDate = dec(2))

        assertThat(changes.from).isEqualTo(dec(3))
        assertThat(changes.created).containsExactly(NewHabitPlan(reading, dec(3)))
        assertThat(changes.schedules).containsExactly(HabitSchedule("t", dec(3), Cadence.TimesPerWeek(3)))
        val changed = changes.updated.first { it.id == "t" }
        assertThat(listOf(changed.minutes, changed.startTime, changed.pending)).containsExactly(60, LocalTime(7, 0), null).inOrder()
        assertThat(changes.updated.first { it.id == "c" }.archivedOn).isEqualTo(dec(3))
    }

    // ---- Validación ----

    @Test
    fun `valida mantra, objetivos, al menos un habito y nombres repetidos`() {
        val train = habit("t", createdOn = dec(1))
        fun errors(p: MonthPrep) = validateMonthPrep(p, listOf(train), dec(26), null)

        assertThat(errors(prep(jan2027, keep(train)))).isEmpty()
        assertThat(errors(prep(jan2027, keep(train)).copy(mantra = "x".repeat(41)))).containsExactly(MonthPrepError.MANTRA_TOO_LONG)
        assertThat(errors(prep(jan2027, keep(train)).copy(mantra = "  " + "x".repeat(40) + "  "))).isEmpty()
        assertThat(errors(prep(jan2027, keep(train)).copy(goals = listOf("y".repeat(61))))).containsExactly(MonthPrepError.GOAL_TOO_LONG)
        assertThat(
            errors(prep(jan2027, keep(train)).copy(goals = listOf("a", "b", "c", "d"))),
        ).containsExactly(MonthPrepError.TOO_MANY_GOALS)
        assertThat(errors(prep(jan2027, drop(train)))).containsExactly(MonthPrepError.NO_HABITS)
        assertThat(errors(prep(jan2027, drop(train), added = listOf(reading)))).isEmpty()
        assertThat(errors(prep(jan2027, keep(train), added = listOf(reading.copy(name = " hábito T "))))).containsExactly(
            MonthPrepError.DUPLICATE_NAME,
        )
        assertThat(errors(prep(jan2027, keep(train) { it.copy(minutes = 3) }))).containsExactly(MonthPrepError.INVALID_HABIT)
        assertThat(errors(prep(YearMonth(2027, 3), keep(train)))).contains(MonthPrepError.MONTH_NOT_PREPARABLE)
        val gone = habit("g", createdOn = dec(1), archivedOn = dec(10))
        assertThat(validateMonthPrep(prep(jan2027, keep(gone)), listOf(gone), dec(26), null)).contains(MonthPrepError.UNKNOWN_HABIT)
    }

    // ---- Pendientes y plan ----

    @Test
    fun `duePendingChanges devuelve solo los pendientes que ya valen, aplicados`() {
        val pending = PendingHabitChange(jan1, Area.MIND, HabitType.AVOID, 15, LocalTime(22, 0))
        val due = habit("d").habit.copy(pending = pending)
        val later = habit("l").habit.copy(pending = pending.copy(from = LocalDate(2027, 2, 1)))
        val none = habit("n").habit

        assertThat(duePendingChanges(listOf(due, later, none), dec(31))).isEmpty()
        val applied = duePendingChanges(listOf(due, later, none), LocalDate(2027, 1, 2)).single()
        assertThat(
            applied,
        ).isEqualTo(due.copy(area = Area.MIND, type = HabitType.AVOID, minutes = 15, startTime = LocalTime(22, 0), pending = null))
    }

    @Test
    fun `el plan preparado guarda mantra y objetivos y conserva solo los logrados iguales`() {
        val current =
            MonthPlan(jan2027, mantra = "Antes", goals = listOf(MonthGoal(0, "API", done = true), MonthGoal(1, "Correr", done = true)))
        val prep = MonthPrep(jan2027, "  Una  cosa ", listOf("API", "Correr 10 km", "  "), emptyList())

        val plan = preparedPlan(current, prep, nowMillis = 7L)

        assertThat(plan.mantra).isEqualTo("Una cosa")
        assertThat(plan.goals).containsExactly(MonthGoal(0, "API", true), MonthGoal(1, "Correr 10 km", false)).inOrder()
        assertThat(plan.preparedAtMillis).isEqualTo(7L)
    }

    @Test
    fun `mantra y objetivos solo se tocan en el mes en curso`() {
        assertThat(isMonthPlanEditable(dec2026, dec(9))).isTrue()
        assertThat(isMonthPlanEditable(jan2027, dec(26))).isFalse()
        assertThat(planWithMantra(null, dec2026, "  ").mantra).isNull()
        assertThat(planWithMantra(null, dec2026, "Calma").mantra).isEqualTo("Calma")
        val plan = MonthPlan(dec2026, goals = listOf(MonthGoal(2, "API")))
        assertThat(planWithGoalDone(plan, 2, true)!!.goals.single().done).isTrue()
        assertThat(planWithGoalDone(plan, 0, true)).isNull()
        assertThat(planWithGoalDone(null, 0, true)).isNull()
    }

    @Test
    fun `los campos de mantra y objetivo quedan en una linea y sin pasar del limite`() {
        assertThat(mantraInput("Una\ncosa" + "x".repeat(50))).hasLength(MANTRA_MAX)
        assertThat(mantraInput("Una\ncosa")).isEqualTo("Una cosa")
        assertThat(monthGoalInput("y".repeat(80))).hasLength(MONTH_GOAL_MAX)
        assertThat(isValidMantra(null)).isTrue()
    }

    private companion object {
        val NOV1 = LocalDate(2026, 11, 1)
    }
}
