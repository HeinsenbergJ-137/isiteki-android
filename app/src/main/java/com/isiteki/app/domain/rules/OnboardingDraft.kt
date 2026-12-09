package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DEFAULT_LIFE_HORIZON_YEARS
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.HabitType
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Borrador del onboarding (Fase 4): se guarda a cada cambio para que, si se cierra la app a mitad,
// al volver siga en el mismo paso y con lo escrito. Codificación propia, sin dependencias.

/**
 * Hábito de la lista del paso 3.
 *
 * @param id clave de la plantilla, o `propio-N` para los creados con «+ Crear el mío».
 */
data class DraftHabit(
    val id: String,
    val draft: HabitDraft,
    val templateKey: String?,
    val selected: Boolean,
)

/**
 * Hoja de hábito abierta en el paso 3, con lo escrito: se guarda con el borrador para que no se
 * pierda si Android mata la app antes de GUARDAR. El hábito no entra en la lista hasta GUARDAR.
 *
 * @param habitId el hábito que se edita, o `null` si es uno nuevo («+ Crear el mío»).
 */
data class DraftEditor(val habitId: String?, val draft: HabitDraft)

data class OnboardingDraft(
    val step: Int = OnboardingStep.IDENTITY,
    val name: String = "",
    val birthDate: LocalDate? = null,
    val lifeHorizonYears: Int = DEFAULT_LIFE_HORIZON_YEARS,
    val futureSelf: List<FutureSelf> = emptyFutureSelf(),
    val habits: List<DraftHabit> = defaultDraftHabits(),
    val reviewTime: LocalTime = DEFAULT_REVIEW_TIME,
    val eveningTime: LocalTime = DEFAULT_EVENING_TIME,
    val hardMode: Boolean = true,
    /** Se llegó al paso desde «editar» del resumen: SIGUIENTE vuelve al paso 7. */
    val returnToSummary: Boolean = false,
    val editor: DraftEditor? = null,
) {
    val selectedHabits: List<DraftHabit> get() = habits.filter { it.selected }
}

/** Las plantillas del catálogo, con las [ONBOARDING_PRESELECTED] primeras marcadas. */
fun defaultDraftHabits(): List<DraftHabit> = HabitTemplates.mapIndexed { i, t ->
    DraftHabit(t.key, t.toDraft(), t.key, selected = i < ONBOARDING_PRESELECTED)
}

/** Siguiente id libre para un hábito propio: `propio-1`, `propio-2`… */
fun nextCustomHabitId(habits: List<DraftHabit>): String {
    val used = habits.filter { it.id.startsWith(CUSTOM_PREFIX) }.mapNotNull { it.id.removePrefix(CUSTOM_PREFIX).toIntOrNull() }
    return CUSTOM_PREFIX + ((used.maxOrNull() ?: 0) + 1)
}

private const val CUSTOM_PREFIX = "propio-"

/** Lo que se guarda: los hábitos marcados, en el orden de la lista, y las frases del yo futuro. */
fun OnboardingDraft.toInput(): OnboardingInput = OnboardingInput(
    name = name.trim(),
    birthDate = birthDate,
    habits = selectedHabits.map { OnboardingHabit(it.draft.copy(name = normalizeTitle(it.draft.name)), it.templateKey) },
    reviewTime = reviewTime,
    lifeHorizonYears = lifeHorizonYears,
    futureSelf = futureSelf.map { it.copy(phrase = it.phrase.trim()) },
)

// ---- Codificación: una línea por campo, `clave=valor`, textos libres con URLEncoder ----

/** Texto del borrador para guardarlo en DataStore. */
fun encodeDraft(draft: OnboardingDraft): String = buildList {
    add("v=$DRAFT_FORMAT")
    add("step=${draft.step}")
    add("name=${enc(draft.name)}")
    draft.birthDate?.let { add("birth=$it") }
    add("horizon=${draft.lifeHorizonYears}")
    draft.futureSelf.forEach { add("future=${it.area.name}|${it.goalHours}|${enc(it.phrase)}") }
    draft.habits.forEach { h ->
        add(
            "habit=${enc(h.id)}|${h.templateKey?.let(::enc) ?: "-"}|${if (h.selected) 1 else 0}|${encHabit(h.draft)}",
        )
    }
    add("review=${draft.reviewTime}")
    add("evening=${draft.eveningTime}")
    add("hard=${draft.hardMode}")
    add("summary=${draft.returnToSummary}")
    draft.editor?.let { e ->
        add("editor=${e.habitId?.let(::enc) ?: "-"}|${encHabit(e.draft)}")
    }
}.joinToString("\n")

/**
 * Borrador guardado, o `null` si el texto no es un borrador legible (formato antiguo o dañado) o
 * trae valores imposibles (horizonte fuera de rango, meta inválida, hábito no guardable, ids
 * repetidos): entonces el onboarding empieza de cero, nunca falla al pintarse.
 */
fun decodeDraft(text: String?): OnboardingDraft? {
    if (text.isNullOrBlank()) return null
    return runCatching {
        val lines = text.lines().filter { it.isNotBlank() }.map { it.substringBefore('=') to it.substringAfter('=') }
        val one = lines.toMap()
        require(one["v"] == DRAFT_FORMAT)
        val future = lines.filter { it.first == "future" }.map { (_, v) ->
            val (area, goal, phrase) = v.split('|', limit = 3)
            FutureSelf(Area.valueOf(area), dec(phrase), goal.toInt())
        }
        val habits = lines.filter { it.first == "habit" }.map { (_, v) ->
            val p = v.split('|', limit = 9)
            DraftHabit(
                id = dec(p[0]),
                templateKey = p[1].takeIf { it != "-" }?.let(::dec),
                selected = p[2] == "1",
                draft = decHabit(p.drop(3)),
            )
        }
        val editor = one["editor"]?.let { v ->
            val p = v.split('|', limit = 7)
            DraftEditor(habitId = p[0].takeIf { it != "-" }?.let(::dec), draft = decHabit(p.drop(1)))
        }
        val draft = OnboardingDraft(
            step = one.getValue("step").toInt().coerceIn(1, ONBOARDING_STEPS),
            name = dec(one.getValue("name")),
            birthDate = one["birth"]?.let(LocalDate::parse),
            lifeHorizonYears = one.getValue("horizon").toInt(),
            futureSelf = Area.entries.map { area -> future.firstOrNull { it.area == area } ?: FutureSelf(area, "") },
            habits = habits,
            reviewTime = LocalTime.parse(one.getValue("review")),
            eveningTime = LocalTime.parse(one.getValue("evening")),
            hardMode = one.getValue("hard").toBooleanStrict(),
            returnToSummary = one.getValue("summary").toBooleanStrict(),
            editor = editor,
        )
        require(isStructurallyValid(draft))
        draft
    }.getOrNull()
}

/** Lo que el resto del onboarding da por hecho al pintar y al guardar. */
private fun isStructurallyValid(d: OnboardingDraft): Boolean =
    isValidLifeHorizon(d.lifeHorizonYears) &&
        d.futureSelf.all(::isValidFutureSelf) &&
        d.habits.all { validateHabitDraft(it.draft).isEmpty() } &&
        d.habits.map { it.id }.toSet().size == d.habits.size &&
        (d.editor?.habitId == null || d.habits.any { it.id == d.editor.habitId })

private const val DRAFT_FORMAT = "1"

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

private fun dec(s: String): String = URLDecoder.decode(s, "UTF-8")

/**
 * `área|tipo|minutos|cadencia|nombre[|hora]`. La hora (D-028) va al final y solo si la hay: los
 * borradores guardados antes de la Fase 5 se leen igual, sin hora.
 */
private fun encHabit(d: HabitDraft): String =
    "${d.area.name}|${d.type.name}|${d.minutes}|${encCadence(d.cadence)}|${enc(d.name)}" + (d.startTime?.let { "|$it" } ?: "")

private fun decHabit(p: List<String>): HabitDraft = HabitDraft(
    dec(p[4]),
    Area.valueOf(p[0]),
    HabitType.valueOf(p[1]),
    p[2].toInt(),
    decCadence(p[3]),
    p.getOrNull(5)?.let(LocalTime::parse),
)

private fun encCadence(c: Cadence): String = when (c) {
    is Cadence.Days -> "D" + c.days.map { it.ordinal }.sorted().joinToString(",")
    is Cadence.TimesPerWeek -> "W${c.times}"
}

private fun decCadence(s: String): Cadence = when (s.first()) {
    'D' -> Cadence.Days(s.drop(1).split(',').filter { it.isNotEmpty() }.map { DayOfWeek.entries[it.toInt()] }.toSet())
    'W' -> Cadence.TimesPerWeek(s.drop(1).toInt())
    else -> error("Cadencia desconocida: $s")
}
