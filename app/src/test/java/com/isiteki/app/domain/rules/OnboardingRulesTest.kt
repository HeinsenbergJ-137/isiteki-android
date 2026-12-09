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
        // 10 + 45 + 60 + 30 = 145 min: la suma del valor de cada hábito.
        assertThat(habitCounterText(selected)).isEqualTo("4 hábitos · 2 h 25 min al día")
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
        assertThat(habitsAndMinutes(all.take(1))).isEqualTo("1 hábito · 10 min")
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

    // ---- Modo duro (paso 5) ----

    @Test
    fun `ejemplo del modo duro activado y desactivado`() {
        assertThat(hardModeExample(true, 1534, 4160, 4)).isEqualTo("Semana 1.534 de 4.160. Esta no vuelve. Hoy tocan 4 hábitos.")
        assertThat(hardModeExample(false, 1534, 4160, 4)).isEqualTo("Hoy tocan 4 hábitos. Empieza por el más fácil.")
        assertThat(hardModeExample(true, null, 4160, 1)).isEqualTo("Esta semana no vuelve. Hoy toca 1 hábito.")
    }

    private fun LocalDate.plusDays(n: Int) = LocalDate.fromEpochDays(toEpochDays() + n)
}
