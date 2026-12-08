package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.HabitType
import java.text.Normalizer
import kotlinx.datetime.LocalTime

// Onboarding de 1 pantalla, objetivo < 30 s (D-006): nombre, hora de la revisión matutina,
// 1 hábito obligatorio escrito por el usuario y plantillas opcionales de 1 toque.

/** Plantilla de hábito del catálogo. Todas empiezan diarias. */
data class HabitTemplate(
    val key: String,
    val title: String,
    val area: Area,
    val type: HabitType,
)

/**
 * Catálogo de plantillas: hábitos accionables y verificables en un día. Ninguna viene
 * preseleccionada. Tiempo tiene hábitos concretos (prioridades, redes) para que el atributo
 * no dependa solo de "organizarse mejor".
 */
val HabitTemplates: List<HabitTemplate> = listOf(
    HabitTemplate("time_3_priorities", "Definir las 3 prioridades del día", Area.TIME, HabitType.NON_NEGOTIABLE),
    HabitTemplate("time_no_social_wake", "Sin redes sociales la 1.ª hora despierto", Area.TIME, HabitType.AVOID),
    HabitTemplate("time_focus_block", "Bloque de 50 min de foco sin móvil", Area.TIME, HabitType.ASPIRATIONAL),
    HabitTemplate("health_walk", "Caminar 20 min", Area.HEALTH, HabitType.NON_NEGOTIABLE),
    HabitTemplate("health_sleep", "Acostarse antes de las 23:30", Area.HEALTH, HabitType.ASPIRATIONAL),
    HabitTemplate("study_read", "Leer 10 páginas", Area.STUDY_WORK, HabitType.NON_NEGOTIABLE),
    HabitTemplate("hobby_create", "Crear algo durante 30 min", Area.HOBBIES, HabitType.ASPIRATIONAL),
)

const val PROFILE_NAME_MAX = 24
const val HABIT_TITLE_MAX = 48
const val ONBOARDING_MAX_HABITS = 5

/** Hábito propio del onboarding, escrito por el usuario. */
data class CustomHabitInput(
    val title: String,
    val area: Area,
    val type: HabitType,
)

data class OnboardingInput(
    val name: String,
    val reviewTime: LocalTime,
    val mainHabit: CustomHabitInput,
    val templateKeys: Set<String>,
)

enum class OnboardingError {
    NAME_EMPTY,
    NAME_TOO_LONG,
    HABIT_EMPTY,
    HABIT_TOO_LONG,
    TOO_MANY_HABITS,
    DUPLICATE_TITLE,
    UNKNOWN_TEMPLATE,
}

/** Hábito ya resuelto que se va a crear. */
data class NewHabit(
    val title: String,
    val area: Area,
    val type: HabitType,
    val templateKey: String?,
)

/**
 * Si aún cabe otra plantilla con [selectedCount] ya elegidas: el hábito propio cuenta como uno
 * más y el total no puede pasar de [ONBOARDING_MAX_HABITS].
 */
fun canAddTemplate(selectedCount: Int): Boolean = 1 + selectedCount < ONBOARDING_MAX_HABITS

/**
 * Título de hábito normalizado: espacios (incluidos saltos de línea y tabuladores) colapsados en
 * uno y sin espacios al principio ni al final. Es la forma con la que se compara y se guarda:
 * «Leer  10» y « Leer 10 » son el mismo hábito que «Leer 10». Antes se pasa a Unicode NFC, para que
 * una «á» escrita como «a» + acento combinante sea el mismo título que la «á» precompuesta.
 */
fun normalizeTitle(title: String): String =
    Normalizer.normalize(title, Normalizer.Form.NFC).replace(Regex("\\s+"), " ").trim()

/**
 * Lo que admite el campo del título mientras se escribe: sin saltos de línea, en NFC y recortado a
 * [HABIT_TITLE_MAX] sobre esa misma forma, la que mide [validateOnboarding]. Así el campo nunca
 * acepta un título que la validación rechace por largo sin decir por qué.
 */
fun habitTitleInput(raw: String): String =
    Normalizer.normalize(raw.replace('\n', ' '), Normalizer.Form.NFC).take(HABIT_TITLE_MAX)

/** Errores del formulario; vacío si se puede iniciar. */
fun validateOnboarding(input: OnboardingInput): Set<OnboardingError> = buildSet {
    val name = input.name.trim()
    if (name.isEmpty()) add(OnboardingError.NAME_EMPTY)
    if (name.length > PROFILE_NAME_MAX) add(OnboardingError.NAME_TOO_LONG)

    val title = normalizeTitle(input.mainHabit.title)
    if (title.isEmpty()) add(OnboardingError.HABIT_EMPTY)
    if (title.length > HABIT_TITLE_MAX) add(OnboardingError.HABIT_TOO_LONG)

    val templates = input.templateKeys.map { key -> HabitTemplates.firstOrNull { it.key == key } }
    if (templates.any { it == null }) add(OnboardingError.UNKNOWN_TEMPLATE)
    if (1 + input.templateKeys.size > ONBOARDING_MAX_HABITS) add(OnboardingError.TOO_MANY_HABITS)

    val titles = (listOf(title) + templates.filterNotNull().map { it.title }).map(::normalizeTitle)
    if (title.isNotEmpty() && titles.map { it.lowercase() }.toSet().size != titles.size) {
        add(OnboardingError.DUPLICATE_TITLE)
    }
}

/**
 * Hábitos a crear, en orden: primero el propio (con su título normalizado, ver [normalizeTitle]),
 * luego las plantillas en el orden del catálogo.
 */
fun habitsToCreate(input: OnboardingInput): List<NewHabit> {
    val main = NewHabit(normalizeTitle(input.mainHabit.title), input.mainHabit.area, input.mainHabit.type, null)
    val templates = HabitTemplates
        .filter { it.key in input.templateKeys }
        .map { NewHabit(it.title, it.area, it.type, it.key) }
    return listOf(main) + templates
}
