package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthGoal
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.PendingHabitChange
import com.isiteki.app.domain.model.Profile
import com.isiteki.app.testing.NOV30
import com.isiteki.app.testing.dec
import com.isiteki.app.testing.habit
import com.isiteki.app.testing.review
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant
import org.junit.Test

// Valores resueltos por fecha y «Prepara el mes» tras la revisión de Codex de la Fase 6 (D-031,
// docs/audit/codex-fase6-review-2026-12-09.md). Diciembre de 2026: el 26 es sábado; el 1/1/2027, viernes.
class MonthPrepRulesTest {

    private val jan2027 = YearMonth(2027, 1)
    private val jan1 = LocalDate(2027, 1, 1)
    private val eight = LocalTime(8, 0)

    /** «Entrenar»: Cuerpo, 30 min, diario y a las 08:00 desde el 30 de noviembre. */
    private val train = habit("t", minutes = 30).let { it.copy(habit = it.habit.copy(title = "Entrenar", startTime = eight)) }

    private fun keep(item: HabitWithSchedules, today: LocalDate = dec(26), change: (HabitDraft) -> HabitDraft = { it }) =
        MonthHabitChoice(item.habit.id, keep = true, draft = change(draftOf(item, today)))

    private fun prep(vararg choices: MonthHabitChoice, month: YearMonth = jan2027, added: List<HabitDraft> = emptyList()) =
        MonthPrep(month, mantra = null, goals = emptyList(), habits = choices.toList(), added = added)

    private fun prepared(item: HabitWithSchedules, change: (HabitDraft) -> HabitDraft): HabitWithSchedules {
        val updated = monthPlanChanges(prep(keep(item, change = change)), listOf(item), dec(26), null).updated.single()
        return item.copy(habit = updated)
    }

    // ---- habitOn ----

    @Test
    fun `habitOn aplica solo los campos del pendiente y desde su dia`() {
        val pending = PendingHabitChange(jan1, minutes = 60, clearTime = true)
        val h = train.habit.copy(pending = pending)
        assertThat(habitOn(h, dec(31))).isEqualTo(h)
        assertThat(habitOn(h, jan1)).isEqualTo(train.habit.copy(minutes = 60, startTime = null))
        assertThat(habitOn(h, LocalDate(2027, 3, 1)).pending).isNull()
        // Un pendiente sin campos no existe.
        assertThat(PendingHabitChange(jan1).isEmpty).isTrue()
    }

    // ---- Codex 5 · «Solo cambia lo preparado» ----

    @Test
    fun `Codex 5 - el pendiente no deshace una edicion posterior de otro campo`() {
        // El 26 preparo solo 30 → 60 min: la hora no entra en el pendiente.
        val ready = prepared(train) { it.copy(minutes = 60) }
        assertThat(ready.habit.pending).isEqualTo(PendingHabitChange(jan1, minutes = 60))
        // El 28 cambio la hora a las 09:00 en la hoja normal.
        val edited = habitAfterEdit(ready.habit, draftOf(ready, dec(28)).copy(startTime = LocalTime(9, 0)), dec(28))
        // El 1 de enero: 60 min y las 09:00 (no vuelven las 08:00).
        val jan = habitOn(edited, jan1)
        assertThat(jan.minutes).isEqualTo(60)
        assertThat(jan.startTime).isEqualTo(LocalTime(9, 0))
    }

    @Test
    fun `Codex 5 - en el mismo campo gana la edicion mas reciente`() {
        val ready = prepared(train) { it.copy(minutes = 60) }
        val edited = habitAfterEdit(ready.habit, draftOf(ready, dec(28)).copy(minutes = 45), dec(28))
        assertThat(edited.pending).isNull()
        assertThat(habitOn(edited, jan1).minutes).isEqualTo(45)
        assertThat(habitOn(edited, dec(28)).minutes).isEqualTo(45)
        // Guardar la hoja sin tocar nada no borra lo preparado.
        val untouched = habitAfterEdit(ready.habit, draftOf(ready, dec(28)), dec(28))
        assertThat(untouched).isEqualTo(ready.habit)
    }

    @Test
    fun `Codex 5 - quitar la hora se distingue de no cambiarla`() {
        val ready = prepared(train) { it.copy(startTime = null) }
        assertThat(ready.habit.pending).isEqualTo(PendingHabitChange(jan1, clearTime = true))
        assertThat(habitOn(ready.habit, dec(31)).startTime).isEqualTo(eight)
        assertThat(habitOn(ready.habit, jan1).startTime).isNull()
        // Editar la hora en la hoja normal antes del día 1 anula ese «quitar».
        val edited = habitAfterEdit(ready.habit, draftOf(ready, dec(28)).copy(startTime = LocalTime(6, 30)), dec(28))
        assertThat(edited.pending).isNull()
        assertThat(habitOn(edited, jan1).startTime).isEqualTo(LocalTime(6, 30))
    }

    // ---- Codex 11 · el nombre también espera al día 1 ----

    @Test
    fun `Codex 11 - renombrar para enero no cambia Hoy en diciembre`() {
        val ready = prepared(train) { it.copy(name = "Leer tesis") }
        assertThat(ready.habit.title).isEqualTo("Entrenar")
        assertThat(scheduledOn(listOf(ready), dec(31)).single().habit.title).isEqualTo("Entrenar")
        assertThat(scheduledOn(listOf(ready), jan1).single().habit.title).isEqualTo("Leer tesis")
        assertThat(draftOf(ready, jan1).name).isEqualTo("Leer tesis")
    }

    // ---- Codex 4 · avisos y límites del día del cambio ----

    @Test
    fun `Codex 4 - el aviso del dia 1 sale con la hora y los minutos preparados`() {
        val noTime = train.copy(habit = train.habit.copy(startTime = null))
        val ready = prepared(noTime) { it.copy(startTime = LocalTime(7, 0), minutes = 60) }
        val madrid = TimeZone.of("Europe/Madrid")
        val profile = Profile("p", "Ana", startDate = NOV30, reviewTime = LocalTime(8, 0), birthDate = null)
        val input = ReminderInput(
            profile,
            listOf(ready),
            emptyList(),
            emptyList(),
            (1..31).map { review(dec(it)) },
            ReminderSettings(plannedDates = setOf(dec(31), jan1)),
        )
        // Programado el 31 a las 20:00, hasta el 2 a las 06:00.
        val from = LocalDateTime(dec(31), LocalTime(20, 0)).toInstant(madrid)
        val to = LocalDateTime(LocalDate(2027, 1, 2), LocalTime(6, 0)).toInstant(madrid)
        val habitReminders = remindersBetween(from, to, madrid, input).filter { it.kind == ReminderKind.HABIT }
        assertThat(habitReminders.map { it.date to it.time }).containsExactly(jan1 to LocalTime(7, 0))
        assertThat(habitReminders.single().minutes).isEqualTo(60)
    }

    @Test
    fun `Codex 4 - el limite de minutos del plan usa los minutos del dia planificado`() {
        val ready = prepared(train) { it.copy(minutes = 60) }
        // El 31: 30 min → hasta 60. El 1: 60 min → hasta 120 (D-028).
        val plan = DayPlan("t", jan1, minutes = 120)
        assertThat(checkPlan(ready, plan, today = dec(31))).isEqualTo(PlanCheck.OK)
        assertThat(checkPlan(ready, plan.copy(localDate = dec(31)), today = dec(31))).isEqualTo(PlanCheck.MINUTES_OUT_OF_RANGE)
    }

    // ---- Codex 10 · preparar el mes en curso con hoy ya cerrado ----

    @Test
    fun `Codex 10 - si el primer dia editable es manana, el cambio queda pendiente`() {
        val jan3 = LocalDate(2027, 1, 3)
        val choice = keep(train, today = jan3) { it.copy(minutes = 60, area = Area.MIND) }
        // El reloj volvió al 3 después de confirmar su revisión: los cambios valen desde el 4.
        val changes = monthPlanChanges(prep(choice), listOf(train), today = jan3, lastReviewedDate = jan3)
        assertThat(changes.from).isEqualTo(LocalDate(2027, 1, 4))
        val changed = changes.updated.single()
        assertThat(habitOn(changed, jan3)).isEqualTo(changed) // el 3 no cambia
        assertThat(changed.pending).isEqualTo(PendingHabitChange(LocalDate(2027, 1, 4), area = Area.MIND, minutes = 60))
        // Con hoy abierto vale ya, como la hoja normal.
        val now = monthPlanChanges(prep(choice), listOf(train), today = jan3, lastReviewedDate = LocalDate(2027, 1, 2))
        assertThat(now.updated.single().minutes).isEqualTo(60)
        assertThat(now.updated.single().pending).isNull()
    }

    // ---- Codex 7 · formulario caducado, reintento y re-preparar ----

    @Test
    fun `Codex 7 - un formulario abierto el 7 y guardado el 8 se rechaza`() {
        val p = prep(keep(train, today = LocalDate(2027, 1, 7)))
        assertThat(validateMonthPrep(p, listOf(train), LocalDate(2027, 1, 7), null)).isEmpty()
        assertThat(validateMonthPrep(p, listOf(train), LocalDate(2027, 1, 8), null)).containsExactly(MonthPrepError.MONTH_NOT_PREPARABLE)
    }

    @Test
    fun `Codex 7 - un reintento no da nombre repetido ni crea dos veces y uno caducado se detecta`() {
        val reading = HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(setOf(DayOfWeek.MONDAY)))
        val p = prep(keep(train), added = listOf(reading))
        val first = monthPlanChanges(p, listOf(train), dec(26), null)
        val created = first.created.single()
        // Lo que dejó guardado el primer LISTO.
        val leer = habit(created.id, createdOn = jan1, days = setOf(DayOfWeek.MONDAY))
            .let { it.copy(habit = it.habit.copy(title = "Leer", area = Area.MIND, type = HabitType.ASPIRATIONAL, minutes = 20)) }
        val saved = MonthPlan(jan2027, preparedAtMillis = 5L)

        assertThat(validateMonthPrep(p, listOf(train, leer), dec(26), null)).isEmpty()
        val retry = monthPlanChanges(p, listOf(train, leer), dec(26), null)
        assertThat(retry.isEmpty).isTrue()
        assertThat(prepVersionCheck(p, saved, retry, listOf(train, leer))).isEqualTo(PrepVersion.RETRY)
        assertThat(prepVersionCheck(p, null, first, listOf(train))).isEqualTo(PrepVersion.FRESH)
        // Otro formulario abierto antes con un mantra distinto ya no sobrescribe la preparación.
        val stale = p.copy(mantra = "Otra cosa", added = emptyList())
        assertThat(prepVersionCheck(stale, saved, monthPlanChanges(stale, listOf(train, leer), dec(26), null), listOf(train, leer)))
            .isEqualTo(PrepVersion.STALE)
        // Uno abierto sobre la versión guardada sí vale.
        assertThat(prepVersionCheck(stale.copy(openedPreparedAt = 5L), saved, retry, listOf(train, leer))).isEqualTo(PrepVersion.FRESH)
    }

    @Test
    fun `segunda pasada 1 - un alta con el mismo id y otros valores no es reintento sino STALE`() {
        val reading = HabitDraft("Leer", Area.MIND, HabitType.ASPIRATIONAL, 20, Cadence.Days(setOf(DayOfWeek.MONDAY)))
        val p = prep(keep(train), added = listOf(reading))
        val id = monthPlanChanges(p, listOf(train), dec(26), null).created.single().id
        // El primer LISTO guardó «Leer» tal cual; otro formulario abierto sobre la misma versión
        // trae «Leer» en la misma posición (mismo id) con otros valores.
        val leer = habit(id, createdOn = jan1, days = setOf(DayOfWeek.MONDAY))
            .let { it.copy(habit = it.habit.copy(title = "Leer", area = Area.MIND, type = HabitType.ASPIRATIONAL, minutes = 20)) }
        val saved = MonthPlan(jan2027, preparedAtMillis = 5L)
        val existing = listOf(train, leer)
        fun check(other: HabitDraft): PrepVersion {
            val q = p.copy(added = listOf(other))
            return prepVersionCheck(q, saved, monthPlanChanges(q, existing, dec(26), null), existing)
        }

        assertThat(check(reading)).isEqualTo(PrepVersion.RETRY)
        assertThat(check(reading.copy(name = " Leer "))).isEqualTo(PrepVersion.RETRY)
        assertThat(check(reading.copy(minutes = 45))).isEqualTo(PrepVersion.STALE)
        assertThat(check(reading.copy(area = Area.BODY))).isEqualTo(PrepVersion.STALE)
        assertThat(check(reading.copy(type = HabitType.NON_NEGOTIABLE))).isEqualTo(PrepVersion.STALE)
        assertThat(check(reading.copy(startTime = LocalTime(7, 0)))).isEqualTo(PrepVersion.STALE)
        assertThat(check(reading.copy(cadence = Cadence.TimesPerWeek(2)))).isEqualTo(PrepVersion.STALE)
    }

    @Test
    fun `Codex 7 - re-preparar abre el borrador con lo ya preparado para el mes`() {
        val out = habit("o", createdOn = NOV30, archivedOn = jan1)
        val ready = prepared(train) { it.copy(minutes = 60) }
        val weekly = ready.copy(schedules = ready.schedules + HabitSchedule("t", jan1, Cadence.TimesPerWeek(3)))
        val added = habit("n", createdOn = jan1)
        val gone = habit("g", createdOn = NOV30, archivedOn = dec(10))
        val plan = MonthPlan(jan2027, mantra = "Calma", goals = listOf(MonthGoal(1, "API")), preparedAtMillis = 9L)

        val draft = requireNotNull(monthPrepDraft(jan2027, listOf(weekly, out, added, gone), plan, dec(27), null))

        assertThat(draft.mantra).isEqualTo("Calma")
        assertThat(draft.goals).containsExactly(null, "API", null).inOrder()
        assertThat(draft.openedPreparedAt).isEqualTo(9L)
        assertThat(draft.habits.map { it.habitId to it.keep }).containsExactly("t" to true, "o" to false, "n" to true)
        val t = draft.habits.first { it.habitId == "t" }.draft
        assertThat(t.minutes).isEqualTo(60)
        assertThat(t.cadence).isEqualTo(Cadence.TimesPerWeek(3))
        // Fuera del 25 al 7 no hay formulario.
        assertThat(monthPrepDraft(jan2027, listOf(weekly), plan, dec(20), null)).isNull()
    }

    // ---- Contador y sugerencia de la pantalla ----

    @Test
    fun `el contador suma los que siguen y los nuevos y avisa con mas de 6`() {
        val out = MonthHabitChoice("x", keep = false, draft = draftOf(train, dec(26)))
        val five = List(5) { NEW_HABIT_DEFAULTS.copy(name = "H$it", minutes = 30) }
        val p = prep(keep(train), out, added = five)
        assertThat(preparedDrafts(p)).hasSize(6)
        assertThat(prepCounterText(p)).isEqualTo("6 hábitos · 3 h de media al día")
        assertThat(isPrepCrowded(p)).isFalse()
        assertThat(isPrepCrowded(p.copy(added = five + NEW_HABIT_DEFAULTS.copy(name = "H6")))).isTrue()
        assertThat(prepCounterText(prep(out))).isEqualTo("0 hábitos · 0 min de media al día")
        // Segunda pasada 3: un semanal pesa su carga semanal / 7. 30 × 7 + 30 × 2 = 270 → 39 min.
        val call = NEW_HABIT_DEFAULTS.copy(name = "Llamar", minutes = 30, cadence = Cadence.TimesPerWeek(2))
        assertThat(prepCounterText(prep(keep(train), added = listOf(call)))).isEqualTo("2 hábitos · 39 min de media al día")
    }

    @Test
    fun `el mantra sugerido es el del mes en curso`() {
        val plans = listOf(MonthPlan(YearMonth(2026, 12), mantra = "Una cosa a la vez."))
        assertThat(mantraSuggestion(plans, dec(26))).isEqualTo("Una cosa a la vez.")
        assertThat(mantraSuggestion(plans, jan1)).isNull()
    }
}
