package com.isiteki.app.domain.rules

import com.google.common.truth.Truth.assertThat
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import kotlinx.datetime.LocalTime
import org.junit.Test

class OnboardingRulesTest {

    private val input = OnboardingInput(
        name = "Neo",
        reviewTime = LocalTime(7, 30),
        mainHabit = CustomHabitInput("Leer 10", Area.STUDY_WORK, HabitType.NON_NEGOTIABLE),
        templateKeys = emptySet(),
    )

    // ---- canAddTemplate ----

    @Test
    fun `caben plantillas hasta llegar a 5 habitos contando el propio`() {
        assertThat(canAddTemplate(0)).isTrue()
        assertThat(canAddTemplate(ONBOARDING_MAX_HABITS - 2)).isTrue() // 1 + 3 = 4: cabe una más
        assertThat(canAddTemplate(ONBOARDING_MAX_HABITS - 1)).isFalse() // 1 + 4 = 5: lleno
        assertThat(canAddTemplate(ONBOARDING_MAX_HABITS)).isFalse()
    }

    @Test
    fun `canAddTemplate y validateOnboarding usan el mismo limite`() {
        val keys = HabitTemplates.map { it.key }
        for (count in 0..keys.size) {
            val chosen = keys.take(count).toSet()
            val tooMany = OnboardingError.TOO_MANY_HABITS in validateOnboarding(input.copy(templateKeys = chosen))
            // Si cabe una más con count - 1 elegidas, con count elegidas el formulario es válido.
            if (count > 0) assertThat(tooMany).isEqualTo(!canAddTemplate(count - 1))
        }
    }

    // ---- normalizeTitle ----

    @Test
    fun `normalizeTitle colapsa espacios y recorta`() {
        assertThat(normalizeTitle("Leer  10")).isEqualTo("Leer 10")
        assertThat(normalizeTitle("  Leer\t10 \n")).isEqualTo("Leer 10")
        assertThat(normalizeTitle("Leer 10")).isEqualTo("Leer 10")
        assertThat(normalizeTitle("   ")).isEmpty()
        assertThat(normalizeTitle("")).isEmpty()
    }

    @Test
    fun `un titulo con espacios de mas es duplicado de la plantilla`() {
        val dup = input.copy(mainHabit = input.mainHabit.copy(title = "  leer   10  páginas "), templateKeys = setOf("study_read"))
        assertThat(validateOnboarding(dup)).contains(OnboardingError.DUPLICATE_TITLE)
    }

    @Test
    fun `un acento combinante no esquiva el control de duplicados`() {
        // «á» escrita como «a» + U+0301: se ve igual que la plantilla «Leer 10 páginas».
        val decomposed = "Leer 10 páginas"
        assertThat(normalizeTitle(decomposed)).isEqualTo("Leer 10 páginas")
        val dup = input.copy(mainHabit = input.mainHabit.copy(title = decomposed), templateKeys = setOf("study_read"))
        assertThat(validateOnboarding(dup)).contains(OnboardingError.DUPLICATE_TITLE)
    }

    @Test
    fun `el campo recorta el titulo en la misma forma que mide la validacion`() {
        // U+0958 ocupa 1 unidad, pero en NFC se descompone en 2: el campo ya recorta en NFC.
        val field = habitTitleInput("x".repeat(HABIT_TITLE_MAX - 1) + "क़")
        assertThat(field.length).isAtMost(HABIT_TITLE_MAX)
        val form = input.copy(mainHabit = input.mainHabit.copy(title = field))
        assertThat(validateOnboarding(form)).doesNotContain(OnboardingError.HABIT_TOO_LONG)
        assertThat(habitTitleInput("Leer\n10")).isEqualTo("Leer 10")
    }

    @Test
    fun `un titulo solo con espacios cuenta como vacio`() {
        val blank = input.copy(mainHabit = input.mainHabit.copy(title = " \n\t "))
        assertThat(validateOnboarding(blank)).containsExactly(OnboardingError.HABIT_EMPTY)
    }

    @Test
    fun `el habito propio se guarda con el titulo normalizado`() {
        val messy = input.copy(mainHabit = input.mainHabit.copy(title = "  Leer   10 "))
        assertThat(validateOnboarding(messy)).isEmpty()
        assertThat(habitsToCreate(messy).single().title).isEqualTo("Leer 10")
    }

    @Test
    fun `el limite de longitud se mide sobre el titulo normalizado`() {
        val padded = "a".repeat(HABIT_TITLE_MAX) + "   "
        assertThat(validateOnboarding(input.copy(mainHabit = input.mainHabit.copy(title = padded)))).isEmpty()
        val tooLong = "a".repeat(HABIT_TITLE_MAX + 1)
        assertThat(validateOnboarding(input.copy(mainHabit = input.mainHabit.copy(title = tooLong))))
            .containsExactly(OnboardingError.HABIT_TOO_LONG)
    }
}
