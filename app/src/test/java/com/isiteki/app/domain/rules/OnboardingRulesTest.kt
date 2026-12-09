package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.testing.dec
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Test

class OnboardingRulesTest {

    private val today = dec(8)

    // ---- Plantillas y paso 3 ----

    @Test
    fun `el paso 3 empieza con las 4 primeras plantillas marcadas`() {
        val habits = defaultDraftHabits()
        assertThat(habits.map { it.draft.name }).containsExactly(
            "Planificar el día",
            "Entrenar",
            "Trabajo profundo",
            "Llamar a mamá",
            "Leer 20 min",
            "Dormir 7 h",
            "Pantallas después de las 23:00",
            "Cena sin móvil",
        ).inOrder()
        assertThat(habits.filter { it.selected }.map { it.id })
            .containsExactly("mind_plan_day", "body_train", "career_deep_work", "family_call_mom").inOrder()
        assertThat(HabitTemplates.map { it.key }.toSet()).hasSize(HabitTemplates.size)
    }

    @Test
    fun `contador del paso 3 con las 4 plantillas por defecto`() {
        val selected = defaultDraftHabits().filter { it.selected }.map { it.draft }
        // Carga semanal / 7: 10 × 7 + 45 × 5 + 60 × 5 + 30 × 2 = 655 min → 94 min al día (D-031).
        assertThat(habitCounterText(selected)).isEqualTo("4 hábitos · 1 h 34 min de media al día")
    }

    @Test
    fun `segunda pasada 3 - la carga diaria sale de la cadencia y no suma un semanal como diario`() {
        val base = HabitDraft("H", Area.MIND, HabitType.ASPIRATIONAL, 30, Cadence.TimesPerWeek(2))
        assertThat(weeklyMinutes(base)).isEqualTo(60)
        assertThat(weeklyMinutes(base.copy(minutes = 45, cadence = Cadence.Days(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))))).isEqualTo(90)
        // 2 × 30 min a la semana = 8,57 min al día → 9 min, no 30.
        assertThat(habitLoadText(listOf(base))).isEqualTo("1 hábito · 9 min de media al día")
        // Diario 60 + semanal 2 × 30: 480 / 7 = 68,6 → 1 h 9 min.
        assertThat(habitLoadText(listOf(base, base.copy(minutes = 60, cadence = Cadence.Days(DayOfWeek.entries.toSet())))))
            .isEqualTo("2 hábitos · 1 h 9 min de media al día")
        assertThat(habitLoadText(emptyList())).isEqualTo("0 hábitos · 0 min de media al día")
    }

    @Test
    fun `menos de 3 bloquea y mas de 6 solo avisa`() {
        val all = defaultDraftHabits().map { it.draft }
        assertThat(habitCount(2)).isEqualTo(HabitCount.TOO_FEW)
        assertThat(habitCounterText(all.take(2))).isEqualTo("Elige al menos 3.")
        assertThat(habitCount(3)).isEqualTo(HabitCount.OK)
        assertThat(habitCount(6)).isEqualTo(HabitCount.OK)
        assertThat(habitCount(7)).isEqualTo(HabitCount.MANY)
        assertThat(habitCounterText(all.take(7))).isEqualTo("Más de 6 al principio suele acabar en abandono.")
        assertThat(habitLoadText(all.take(1))).isEqualTo("1 hábito · 10 min de media al día")
    }

    @Test
    fun `detalle de cada plantilla como en la especificacion`() {
        val byKey = HabitTemplates.associate { it.key to habitDetailText(it.toDraft()) }
        assertThat(byKey["mind_plan_day"]).isEqualTo("Mente · 10 min · todos los días")
        assertThat(byKey["body_train"]).isEqualTo("Cuerpo · 45 min · L M X J V")
        assertThat(byKey["family_call_mom"]).isEqualTo("Familia · 30 min · 2 veces por semana")
        assertThat(byKey["mind_no_screens"]).isEqualTo("Mente · evitar · 30 min · todos los días")
        assertThat(cadenceText(Cadence.TimesPerWeek(1))).isEqualTo("1 vez por semana")
        assertThat(cadenceText(Cadence.Days(setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY)))).isEqualTo("L D")
    }

    // ---- Paso 1 ----

    @Test
    fun `el paso 1 exige nombre y fecha de nacimiento valida`() {
        val birth = LocalDate(2000, 1, 1)
        assertThat(canLeaveIdentity("Neo", birth, today)).isTrue()
        assertThat(canLeaveIdentity("  ", birth, today)).isFalse()
        assertThat(canLeaveIdentity("Neo", null, today)).isFalse()
        assertThat(canLeaveIdentity("Neo", today.plusDays(1), today)).isFalse()
        assertThat(canLeaveIdentity("Neo", LocalDate(1900, 1, 1), today)).isFalse()
        assertThat(canLeaveIdentity("x".repeat(PROFILE_NAME_MAX + 1), birth, today)).isFalse()
    }

    @Test
    fun `los campos recortan a su maximo y a una linea`() {
        assertThat(profileNameInput("x".repeat(30))).hasLength(PROFILE_NAME_MAX)
        assertThat(profileNameInput("Ne\no")).isEqualTo("Ne o")
        assertThat(futureSelfInput("y".repeat(100))).hasLength(FUTURE_SELF_MAX)
        assertThat(normalizeTitle("  Leer \n 10  ")).isEqualTo("Leer 10")
    }

    // ---- Validación de lo que se guarda ----

    private val input = OnboardingInput(
        name = "Neo",
        birthDate = LocalDate(2000, 1, 1),
        habits = defaultDraftHabits().filter { it.selected }.map { OnboardingHabit(it.draft, it.templateKey) },
        futureSelf = emptyFutureSelf(),
    )

    @Test
    fun `onboarding valido con los valores por defecto`() {
        assertThat(validateOnboarding(input)).isEmpty()
        assertThat(input.reviewTime).isEqualTo(LocalTime(8, 0))
        assertThat(input.lifeHorizonYears).isEqualTo(80)
    }

    @Test
    fun `onboarding invalido dice por que`() {
        assertThat(validateOnboarding(input.copy(name = " "))).containsExactly(OnboardingError.NAME_EMPTY)
        assertThat(validateOnboarding(input.copy(habits = emptyList()))).containsExactly(OnboardingError.NO_HABITS)
        assertThat(validateOnboarding(input.copy(lifeHorizonYears = 49))).containsExactly(OnboardingError.HORIZON_OUT_OF_RANGE)
        val badGoal = input.copy(futureSelf = listOf(FutureSelf(Area.MIND, "Leer", 150)))
        assertThat(validateOnboarding(badGoal)).containsExactly(OnboardingError.FUTURE_SELF_INVALID)
        val repeated = input.copy(futureSelf = listOf(FutureSelf(Area.MIND, "a"), FutureSelf(Area.MIND, "b")))
        assertThat(validateOnboarding(repeated)).containsExactly(OnboardingError.FUTURE_SELF_INVALID)
        val badHabit = input.copy(habits = listOf(OnboardingHabit(HabitDraft("", Area.MIND, HabitType.NON_NEGOTIABLE, 30, EVERY_DAY))))
        assertThat(validateOnboarding(badHabit)).containsExactly(OnboardingError.HABIT_INVALID)
    }

    @Test
    fun `metas de 100 a 2000 h en pasos de 100`() {
        assertThat(isValidGoalHours(100)).isTrue()
        assertThat(isValidGoalHours(2000)).isTrue()
        assertThat(isValidGoalHours(500)).isTrue()
        assertThat(isValidGoalHours(0)).isFalse()
        assertThat(isValidGoalHours(2100)).isFalse()
        assertThat(isValidGoalHours(550)).isFalse()
    }

    // ---- Borrador ----

    @Test
    fun `el borrador se codifica y se recupera igual`() {
        val draft = OnboardingDraft(
            step = 4,
            name = "Jesús | 100% = sí",
            birthDate = LocalDate(1995, 6, 15),
            lifeHorizonYears = 90,
            futureSelf = emptyFutureSelf().map {
                if (it.area ==
                    Area.BODY
                ) {
                    it.copy(phrase = "75 kg,\ncorro|10 km", goalHours = 800)
                } else {
                    it
                }
            },
            habits = defaultDraftHabits().map { if (it.id == "body_train") it.copy(selected = false) else it } +
                DraftHabit("propio-1", HabitDraft("Meditar = calma", Area.MIND, HabitType.AVOID, 15, Cadence.TimesPerWeek(3)), null, true),
            reviewTime = LocalTime(7, 15),
            eveningTime = LocalTime(22, 30),
            hardMode = false,
            returnToSummary = true,
        )
        assertThat(decodeDraft(encodeDraft(draft))).isEqualTo(draft)
        assertThat(decodeDraft(encodeDraft(OnboardingDraft()))).isEqualTo(OnboardingDraft())
    }

    @Test
    fun `un borrador legible con valores imposibles o de otra version empieza de cero (Codex F4-3)`() {
        val full = OnboardingDraft(name = "Neo", birthDate = LocalDate(2000, 1, 1), step = OnboardingStep.HABITS)
        val text = encodeDraft(full)
        assertThat(decodeDraft(text)).isEqualTo(full)
        // Cambiando una sola cosa cada vez.
        assertThat(decodeDraft(text.replace("horizon=80", "horizon=0"))).isNull()
        assertThat(decodeDraft(text.replace("v=1", "v=2"))).isNull()
        assertThat(decodeDraft(text.replaceFirst("|45|", "|0|"))).isNull() // minutos de un hábito
        assertThat(decodeDraft(text.replace("future=MIND|500|", "future=MIND|150|"))).isNull()
    }

    @Test
    fun `el borrador guarda la hora del habito y lee los de antes sin hora (D-028)`() {
        val timed = HabitDraft("Entrenar", Area.BODY, HabitType.NON_NEGOTIABLE, 45, EVERY_DAY, LocalTime(7, 0))
        val draft = OnboardingDraft(habits = listOf(DraftHabit("propio-1", timed, null, true)), editor = DraftEditor(null, timed))
        assertThat(decodeDraft(encodeDraft(draft))).isEqualTo(draft)
        // Un borrador anterior a la Fase 5 (sin el campo de la hora) se lee con los hábitos sin hora.
        val old = encodeDraft(OnboardingDraft())
        assertThat(old).doesNotContain("|07:00")
        assertThat(decodeDraft(old)!!.habits.all { it.draft.startTime == null }).isTrue()
    }

    @Test
    fun `la hoja abierta se guarda con el borrador (Codex F4-5)`() {
        val editing = OnboardingDraft(editor = DraftEditor(null, HabitDraft("Medi", Area.MIND, HabitType.ASPIRATIONAL, 15, EVERY_DAY)))
        assertThat(decodeDraft(encodeDraft(editing))).isEqualTo(editing)
        val template = OnboardingDraft(editor = DraftEditor("body_train", HabitTemplates[1].toDraft().copy(name = "")))
        assertThat(decodeDraft(encodeDraft(template))).isEqualTo(template)
        // Una hoja de un hábito que no está en la lista no es un borrador válido.
        val orphan = OnboardingDraft(editor = DraftEditor("nope", NEW_HABIT_DEFAULTS))
        assertThat(decodeDraft(encodeDraft(orphan))).isNull()
    }

    @Test
    fun `un borrador ilegible empieza de cero sin fallar`() {
        assertThat(decodeDraft(null)).isNull()
        assertThat(decodeDraft("")).isNull()
        assertThat(decodeDraft("basura")).isNull()
        assertThat(decodeDraft("v=99\nstep=3")).isNull()
    }

    @Test
    fun `al guardar entran solo los marcados, en su orden y con titulo normalizado`() {
        val draft = OnboardingDraft(
            name = " Neo ",
            birthDate = LocalDate(2000, 1, 1),
            habits = listOf(
                DraftHabit("a", HabitDraft("  Leer   10 ", Area.MIND, HabitType.ASPIRATIONAL, 20, EVERY_DAY), null, true),
                DraftHabit("b", HabitDraft("Correr", Area.BODY, HabitType.ASPIRATIONAL, 30, EVERY_DAY), null, false),
                DraftHabit("c", HabitTemplates.first().toDraft(), HabitTemplates.first().key, true),
            ),
        )
        val out = draft.toInput()
        assertThat(out.name).isEqualTo("Neo")
        assertThat(out.habits.map { it.draft.name }).containsExactly("Leer 10", "Planificar el día").inOrder()
        assertThat(out.habits.map { it.templateKey }).containsExactly(null, "mind_plan_day").inOrder()
    }

    @Test
    fun `ids de habitos propios sin repetir`() {
        val base = defaultDraftHabits()
        assertThat(nextCustomHabitId(base)).isEqualTo("propio-1")
        val one = base + DraftHabit("propio-1", NEW_HABIT_DEFAULTS, null, true)
        assertThat(nextCustomHabitId(one)).isEqualTo("propio-2")
    }

    // ---- Terminar (EMPEZAR) ----

    private fun habit(name: String) = OnboardingHabit(HabitDraft(name, Area.MIND, HabitType.ASPIRATIONAL, 10, EVERY_DAY))

    private val ready = OnboardingInput(
        name = "Neo",
        birthDate = LocalDate(2000, 1, 1),
        habits = listOf(habit("Leer"), habit("Correr"), habit("Meditar")),
    )

    @Test
    fun `terminar exige nombre, nacimiento y al menos 3 habitos (Codex F4-1)`() {
        assertThat(finishOnboardingErrors(ready, today)).isEmpty()
        assertThat(finishOnboardingErrors(ready.copy(habits = ready.habits.take(2)), today)).containsExactly(OnboardingError.TOO_FEW_HABITS)
        assertThat(finishOnboardingErrors(ready.copy(birthDate = null), today)).containsExactly(OnboardingError.BIRTH_DATE_INVALID)
        assertThat(finishOnboardingErrors(ready.copy(birthDate = dec(9)), today)).containsExactly(OnboardingError.BIRTH_DATE_INVALID)
        assertThat(finishOnboardingErrors(ready.copy(habits = emptyList()), today)).containsExactly(OnboardingError.NO_HABITS)
    }

    @Test
    fun `dos habitos con el mismo titulo no se pueden guardar (Codex F4-4)`() {
        val upper = ready.copy(habits = ready.habits + habit("  LEER "))
        assertThat(validateOnboarding(upper)).containsExactly(OnboardingError.DUPLICATE_TITLE)
        // «Café» precompuesto frente a «Cafe» + acento combinante: el mismo título.
        val accents = ready.copy(habits = ready.habits + habit("Café") + habit("cafe\u0301"))
        assertThat(validateOnboarding(accents)).containsExactly(OnboardingError.DUPLICATE_TITLE)
        assertThat(hasDuplicateTitles(listOf("Leer", "Leer 20 min"))).isFalse()
    }

    @Test
    fun `el nacimiento admite exactamente 120 anos atras (Codex F4-9)`() {
        assertThat(minBirthDate(today)).isEqualTo(LocalDate(1906, 12, 8))
        assertThat(isValidBirthDate(LocalDate(1906, 12, 8), today)).isTrue()
        assertThat(isValidBirthDate(LocalDate(1906, 12, 7), today)).isFalse()
        assertThat(isValidBirthDate(LocalDate(1906, 1, 1), today)).isFalse()
        assertThat(isValidBirthDate(today, today)).isTrue()
    }

    @Test
    fun `habitos que tocan un dia, fijos de ese dia y todos los semanales (Codex F4-10)`() {
        val mondays = HabitDraft("Lunes", Area.MIND, HabitType.ASPIRATIONAL, 10, Cadence.Days(setOf(DayOfWeek.MONDAY)))
        val weekly = HabitDraft("Semanal", Area.MIND, HabitType.ASPIRATIONAL, 10, Cadence.TimesPerWeek(2))
        assertThat(habitsDueOn(listOf(mondays, mondays, weekly), dec(13))).isEqualTo(1) // domingo
        assertThat(habitsDueOn(listOf(mondays, mondays, weekly), dec(14))).isEqualTo(3) // lunes
    }

    // ---- Modo duro (paso 5) ----

    @Test
    fun `ejemplo del modo duro activado y desactivado`() {
        assertThat(hardModeExample(true, 1534, 4160, 4)).isEqualTo("Semana 1.534 de 4.160. Esta no vuelve. Hoy tocan 4 hábitos.")
        assertThat(hardModeExample(false, 1534, 4160, 4)).isEqualTo("Hoy tocan 4 hábitos. Empieza por el más fácil.")
        assertThat(hardModeExample(true, null, 4160, 1)).isEqualTo("Esta semana no vuelve. Hoy toca 1 hábito.")
        assertThat(hardModeExample(true, null, 4160, 0)).isEqualTo("Esta semana no vuelve. Hoy no toca ningún hábito.")
        assertThat(hardModeExample(false, null, 4160, 0)).isEqualTo("Hoy no toca ningún hábito. Mañana empiezas.")
    }

    private fun LocalDate.plusDays(n: Int) = LocalDate.fromEpochDays(toEpochDays() + n)
}
