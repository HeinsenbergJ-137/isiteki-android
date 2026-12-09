package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DEFAULT_GOAL_HOURS
import com.isiteki.app.domain.model.DEFAULT_LIFE_HORIZON_YEARS
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitType
import java.text.Normalizer
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus

// Onboarding de 7 pasos (Fase 4, D-025): quién eres, yo futuro, hábitos, horarios, modo duro,
// compañero y resumen. Cada paso trae un valor por defecto para poder pasar rápido.

const val ONBOARDING_STEPS = 7

/** Pasos del onboarding, del 1 al 7. */
object OnboardingStep {
    const val IDENTITY = 1
    const val FUTURE_SELF = 2
    const val HABITS = 3
    const val SCHEDULE = 4
    const val HARD_MODE = 5
    const val PARTNER = 6
    const val SUMMARY = 7
}

const val PROFILE_NAME_MAX = 20
const val FUTURE_SELF_MAX = 80
const val GOAL_HOURS_MIN = 100
const val GOAL_HOURS_MAX = 2000
const val GOAL_HOURS_STEP = 100

/** Por debajo, SIGUIENTE se bloquea en el paso de hábitos. */
const val ONBOARDING_MIN_HABITS = 3

/** Por encima se avisa (sin bloquear): más de 6 al principio suele acabar en abandono. */
const val ONBOARDING_SUGGESTED_MAX_HABITS = 6

/** Plantillas ya marcadas al entrar en el paso de hábitos: las 4 primeras del catálogo. */
const val ONBOARDING_PRESELECTED = 4

/** Año con el que se abre el selector de la fecha de nacimiento. */
const val DEFAULT_BIRTH_YEAR = 2000

val DEFAULT_REVIEW_TIME = LocalTime(8, 0)
val DEFAULT_EVENING_TIME = LocalTime(21, 0)

/** Plantilla de hábito del catálogo, con su valor en minutos y su cadencia. */
data class HabitTemplate(
    val key: String,
    val title: String,
    val area: Area,
    val type: HabitType,
    val minutes: Int,
    val cadence: Cadence,
) {
    fun toDraft() = HabitDraft(title, area, type, minutes, cadence)
}

/** Catálogo del paso de hábitos, en su orden: las [ONBOARDING_PRESELECTED] primeras van marcadas. */
val HabitTemplates: List<HabitTemplate> = listOf(
    HabitTemplate("mind_plan_day", "Planificar el día", Area.MIND, HabitType.NON_NEGOTIABLE, 10, EVERY_DAY),
    HabitTemplate("body_train", "Entrenar", Area.BODY, HabitType.ASPIRATIONAL, 45, WORKDAYS),
    HabitTemplate("career_deep_work", "Trabajo profundo", Area.CAREER, HabitType.NON_NEGOTIABLE, 60, WORKDAYS),
    HabitTemplate("family_call_mom", "Llamar a mamá", Area.FAMILY, HabitType.ASPIRATIONAL, 30, Cadence.TimesPerWeek(2)),
    HabitTemplate("mind_read", "Leer 20 min", Area.MIND, HabitType.ASPIRATIONAL, 20, EVERY_DAY),
    HabitTemplate("mind_sleep", "Dormir 7 h", Area.MIND, HabitType.ASPIRATIONAL, 30, EVERY_DAY),
    HabitTemplate("mind_no_screens", "Pantallas después de las 23:00", Area.MIND, HabitType.AVOID, 30, EVERY_DAY),
    HabitTemplate("family_dinner", "Cena sin móvil", Area.FAMILY, HabitType.ASPIRATIONAL, 30, Cadence.TimesPerWeek(2)),
)

/** Hábito elegido en el onboarding: el de una plantilla (quizá editado) o uno propio (`templateKey` nulo). */
data class OnboardingHabit(val draft: HabitDraft, val templateKey: String? = null)

/**
 * Lo que se guarda al tocar EMPEZAR.
 *
 * @param birthDate el paso 1 la exige ([canLeaveIdentity]); la base la admite vacía para los
 * perfiles anteriores a la Fase 4 (D-019).
 */
data class OnboardingInput(
    val name: String,
    val birthDate: LocalDate?,
    val habits: List<OnboardingHabit>,
    val reviewTime: LocalTime = DEFAULT_REVIEW_TIME,
    val lifeHorizonYears: Int = DEFAULT_LIFE_HORIZON_YEARS,
    val futureSelf: List<FutureSelf> = emptyList(),
)

enum class OnboardingError {
    NAME_EMPTY,
    NAME_TOO_LONG,
    NO_HABITS,

    /** Menos de [ONBOARDING_MIN_HABITS] al terminar el onboarding ([finishOnboardingErrors]). */
    TOO_FEW_HABITS,
    HABIT_INVALID,

    /** Dos hábitos con el mismo título, sin contar mayúsculas ni espacios ([titleKey]). */
    DUPLICATE_TITLE,

    /** Fecha de nacimiento posterior a hoy o de hace más de [BIRTH_YEARS_MAX] años. */
    BIRTH_DATE_INVALID,
    HORIZON_OUT_OF_RANGE,
    FUTURE_SELF_INVALID,
}

/** Edad máxima admitida en la fecha de nacimiento. */
const val BIRTH_YEARS_MAX = 120

/** Fecha de nacimiento más antigua admitida: hoy hace exactamente [BIRTH_YEARS_MAX] años. */
fun minBirthDate(today: LocalDate): LocalDate = today.minus(BIRTH_YEARS_MAX, DateTimeUnit.YEAR)

/** Si [birthDate] es admisible visto desde [today]: no posterior a hoy ni anterior a [minBirthDate]. */
fun isValidBirthDate(birthDate: LocalDate, today: LocalDate): Boolean = birthDate <= today && birthDate >= minBirthDate(today)

fun isValidGoalHours(hours: Int): Boolean = hours in GOAL_HOURS_MIN..GOAL_HOURS_MAX && hours % GOAL_HOURS_STEP == 0

fun isValidLifeHorizon(years: Int): Boolean = years in LIFE_HORIZON_MIN..LIFE_HORIZON_MAX

/** Paso 1: SIGUIENTE se habilita con nombre y fecha de nacimiento válidos. */
fun canLeaveIdentity(name: String, birthDate: LocalDate?, today: LocalDate): Boolean {
    val trimmed = name.trim()
    return trimmed.isNotEmpty() && trimmed.length <= PROFILE_NAME_MAX && birthDate != null && isValidBirthDate(birthDate, today)
}

/** Paso 3: cuántos hábitos hay elegidos frente a los límites del onboarding. */
enum class HabitCount { TOO_FEW, OK, MANY }

fun habitCount(count: Int): HabitCount = when {
    count < ONBOARDING_MIN_HABITS -> HabitCount.TOO_FEW
    count > ONBOARDING_SUGGESTED_MAX_HABITS -> HabitCount.MANY
    else -> HabitCount.OK
}

/**
 * Contador fijo del paso 3: `4 hábitos · 1 h 34 min de media al día` ([habitLoadText]), o el aviso
 * cuando hay menos de 3 o más de 6.
 */
fun habitCounterText(drafts: List<HabitDraft>): String = when (habitCount(drafts.size)) {
    HabitCount.TOO_FEW -> "Elige al menos 3."
    HabitCount.MANY -> "Más de 6 al principio suele acabar en abandono."
    HabitCount.OK -> habitLoadText(drafts)
}

/** Minutos por semana de [draft] según su cadencia: días fijos × minutos, o veces por semana × minutos. */
fun weeklyMinutes(draft: HabitDraft): Int = when (val c = draft.cadence) {
    is Cadence.Days -> c.days.size * draft.minutes
    is Cadence.TimesPerWeek -> c.times * draft.minutes
}

/**
 * `4 hábitos · 1 h 34 min de media al día`: número de hábitos y su carga semanal
 * ([weeklyMinutes]) entre 7, redondeada al minuto (D-031). Un semanal o uno de 5 días no cuenta
 * como diario. La usan el onboarding (contador y resumen) y «Prepara el mes».
 */
fun habitLoadText(drafts: List<HabitDraft>): String {
    val n = drafts.size
    val perDay = (drafts.sumOf { weeklyMinutes(it).toLong() } * 2 + 7) / 14
    return "$n ${if (n == 1) "hábito" else "hábitos"} · ${formatDuration(perDay)} de media al día"
}

/**
 * Título de hábito normalizado: espacios (incluidos saltos de línea y tabuladores) colapsados en
 * uno y sin espacios al principio ni al final. Antes se pasa a Unicode NFC, para que una «á» escrita
 * como «a» + acento combinante sea el mismo título que la «á» precompuesta.
 */
fun normalizeTitle(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFC).replace(Regex("\\s+"), " ").trim()

/**
 * Clave para comparar títulos: normalizado ([normalizeTitle]) y en minúsculas. «Entrenar»,
 * « entrenar » y «ENTRENAR» son el mismo hábito.
 */
fun titleKey(title: String): String = normalizeTitle(title).lowercase()

/** Si hay dos títulos iguales según [titleKey]. */
fun hasDuplicateTitles(titles: List<String>): Boolean = titles.map(::titleKey).let { it.toSet().size != it.size }

/** Lo que admite el campo del nombre mientras se escribe: 1 línea y como mucho [PROFILE_NAME_MAX]. */
fun profileNameInput(raw: String): String = raw.replace('\n', ' ').take(PROFILE_NAME_MAX)

/** Lo que admite una frase del yo futuro mientras se escribe: 1 línea y como mucho [FUTURE_SELF_MAX]. */
fun futureSelfInput(raw: String): String = Normalizer.normalize(raw.replace('\n', ' '), Normalizer.Form.NFC).take(FUTURE_SELF_MAX)

/** Las 4 áreas con su frase vacía y la meta por defecto, en el orden de [Area]. */
fun emptyFutureSelf(): List<FutureSelf> = Area.entries.map { FutureSelf(it, "", DEFAULT_GOAL_HOURS) }

fun isValidFutureSelf(item: FutureSelf): Boolean = item.phrase.trim().length <= FUTURE_SELF_MAX && isValidGoalHours(item.goalHours)

/**
 * Errores estructurales de lo que se va a guardar; vacío si se puede guardar. Es lo que exige la
 * base (al menos un hábito, sin títulos repetidos). Lo que además exige el producto al tocar
 * EMPEZAR (fecha y mínimo de 3) está en [finishOnboardingErrors].
 */
fun validateOnboarding(input: OnboardingInput): Set<OnboardingError> = buildSet {
    val name = input.name.trim()
    if (name.isEmpty()) add(OnboardingError.NAME_EMPTY)
    if (name.length > PROFILE_NAME_MAX) add(OnboardingError.NAME_TOO_LONG)
    if (input.habits.isEmpty()) add(OnboardingError.NO_HABITS)
    if (input.habits.any { validateHabitDraft(it.draft).isNotEmpty() }) add(OnboardingError.HABIT_INVALID)
    if (hasDuplicateTitles(input.habits.map { it.draft.name })) add(OnboardingError.DUPLICATE_TITLE)
    if (!isValidLifeHorizon(input.lifeHorizonYears)) add(OnboardingError.HORIZON_OUT_OF_RANGE)
    val areas = input.futureSelf.map { it.area }
    if (input.futureSelf.any { !isValidFutureSelf(it) } || areas.toSet().size != areas.size) {
        add(OnboardingError.FUTURE_SELF_INVALID)
    }
}

/**
 * Regla única para terminar el onboarding (D-025): lo de [validateOnboarding] más nombre, fecha de
 * nacimiento válida vista desde [today] y al menos [ONBOARDING_MIN_HABITS] hábitos. Se aplica al
 * habilitar EMPEZAR y otra vez justo antes de guardar, venga de donde venga el usuario (Atrás desde
 * «editar», borrador restaurado en el resumen…).
 */
fun finishOnboardingErrors(input: OnboardingInput, today: LocalDate): Set<OnboardingError> = buildSet {
    addAll(validateOnboarding(input))
    if (input.birthDate == null || !isValidBirthDate(input.birthDate, today)) add(OnboardingError.BIRTH_DATE_INVALID)
    if (input.habits.isNotEmpty() && habitCount(input.habits.size) == HabitCount.TOO_FEW) add(OnboardingError.TOO_FEW_HABITS)
}

/** Cuántos de [drafts] tocan el día [date]: los de días fijos que incluyen ese día y todos los semanales. */
fun habitsDueOn(drafts: List<HabitDraft>, date: LocalDate): Int = drafts.count {
    when (val c = it.cadence) {
        is Cadence.Days -> date.dayOfWeek in c.days
        is Cadence.TimesPerWeek -> true
    }
}

/** `L M X J V`, `todos los días` o `2 veces por semana`. */
fun cadenceText(cadence: Cadence): String = when (cadence) {
    is Cadence.TimesPerWeek -> "${cadence.times} ${if (cadence.times == 1) "vez" else "veces"} por semana"
    is Cadence.Days -> if (cadence.days.size == 7) {
        "todos los días"
    } else {
        DayLetters.filter { it.first in cadence.days }.joinToString(" ") { it.second }
    }
}

/** `Mente · 10 min · todos los días`; con `· evitar` delante de los minutos si es a evitar. */
fun habitDetailText(draft: HabitDraft): String = buildList {
    add(draft.area.displayName)
    if (draft.type == HabitType.AVOID) add("evitar")
    add("${draft.minutes} min")
    add(cadenceText(draft.cadence))
}.joinToString(" · ")

private val DayLetters = listOf(
    DayOfWeek.MONDAY to "L",
    DayOfWeek.TUESDAY to "M",
    DayOfWeek.WEDNESDAY to "X",
    DayOfWeek.THURSDAY to "J",
    DayOfWeek.FRIDAY to "V",
    DayOfWeek.SATURDAY to "S",
    DayOfWeek.SUNDAY to "D",
)
