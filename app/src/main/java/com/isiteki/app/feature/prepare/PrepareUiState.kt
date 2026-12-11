package com.isiteki.app.feature.prepare

import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthReflection
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.MONTH_GOALS
import com.isiteki.app.domain.rules.MonthPrep
import com.isiteki.app.domain.rules.MonthPrepError
import com.isiteki.app.domain.rules.habitDetailText
import com.isiteki.app.domain.rules.isPrepCrowded
import com.isiteki.app.domain.rules.prepCounterText
import com.isiteki.app.domain.rules.prepLeadCandidates
import com.isiteki.app.domain.rules.reflectionLine
import com.isiteki.app.domain.rules.validateMonthPrep
import com.isiteki.app.ui.components.EditorUi
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.monthName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** Hábito de «Tus hábitos»: `SIGUE` o `FUERA`; los nuevos llevan `NUEVO` y salen de la lista con `FUERA`. */
data class PrepareHabitUi(
    val key: String,
    val title: String,
    /** `Cuerpo · 45 min · L M X J V · 07:00`. */
    val detail: String,
    val keep: Boolean,
    val isNew: Boolean,
)

/** Hábito que se puede elegir protagonista (D-039): uno que sigue este mes. */
data class LeadOptionUi(val id: String, val title: String, val selected: Boolean)

/** Valor de la reflexión del mes (D-039). */
enum class ReflectionField(val label: String) { FOCUS("FOCO"), ENERGY("ENERGÍA"), PROGRESS("AVANCE") }

/** Reflexión del mes que se cierra: un valor de 1 a 10 (o ninguno) por campo. */
data class ReflectionUi(
    /** `CIERRA DICIEMBRE`. */
    val label: String,
    val values: Map<ReflectionField, Int?>,
    /** `[FOCO 7 · ENERGÍA 5 · AVANCE 8]` o `Sin reflexión.`, la línea que la reabre desde el formulario. */
    val summary: String,
)

data class PrepareUiState(
    val loading: Boolean = true,
    /** `Prepara enero`. */
    val title: String = "",
    /** `ENERO 2027`, la etiqueta de la ventana. */
    val label: String = "",
    /** Hoy no toca preparar ese mes (p. ej., se abrió el 7 y ya es el 8). */
    val unavailable: Boolean = false,
    val mantra: String = "",
    /** El mantra del mes en curso, en gris, como sugerencia. */
    val mantraHint: String = MANTRA_HINT,
    val goals: List<String> = List(MONTH_GOALS) { "" },
    val habits: List<PrepareHabitUi> = emptyList(),
    /** `5 hábitos · 2 h 40 min de media al día`. */
    val counter: String = "",
    /** Más de 6: `Con más de 6, cuesta sostenerlos.` en gris, sin bloquear. */
    val crowded: Boolean = false,
    val canFinish: Boolean = false,
    /** Otra preparación se guardó después de abrir esta: el botón pasa a `VOLVER A ABRIR`. */
    val stale: Boolean = false,
    val error: String? = null,
    val editor: EditorUi? = null,
    /** Reflexión del mes que se cierra; `null` si no se ofrece (preparar el mes en curso). */
    val reflection: ReflectionUi? = null,
    /** Primer paso: la ventana de la reflexión, antes del formulario. */
    val reflectionStep: Boolean = false,
    /** `PROTAGONISTA (opcional)`: los hábitos que siguen, con el elegido marcado. */
    val leadOptions: List<LeadOptionUi> = emptyList(),
    /** Efecto de un solo uso: guardado; texto del aviso para Mes (`Enero preparado.`). */
    val finished: String? = null,
)

internal const val MANTRA_HINT = "Una frase para el mes"
internal const val CROWDED_TEXT = "Con más de 6, cuesta sostenerlos."
internal const val SAVE_FAILED = "No se pudo guardar."

/** Formulario abierto: el borrador de `monthPrepDraft` y lo necesario para validarlo en vivo. */
internal data class PrepareForm(
    val prep: MonthPrep,
    val existing: List<HabitWithSchedules>,
    val today: LocalDate,
    val lastReviewed: LocalDate?,
    val suggestion: String?,
    /** Mes que se cierra y recibe la reflexión (`reflectionMonth`), o `null`. */
    val closing: YearMonth? = null,
    /** Reflexión ya guardada al abrir: la que queda si se salta el paso. */
    val openedReflection: MonthReflection? = null,
)

/** Estado efímero: el formulario (o `null` si hoy no toca) y lo que pasa encima. */
internal data class PrepareModel(
    val month: YearMonth,
    val loading: Boolean = true,
    val form: PrepareForm? = null,
    val editor: EditorUi? = null,
    val saving: Boolean = false,
    val stale: Boolean = false,
    val writeError: String? = null,
    val finished: String? = null,
    /** En la ventana de la reflexión (primer paso). */
    val reflectionStep: Boolean = false,
)

/** Clave de un hábito nuevo del formulario (su posición en [MonthPrep.added]). */
internal fun addedKey(index: Int) = "nuevo-$index"

/** Modelo → lo que se pinta. La validación en vivo es la del dominio (`validateMonthPrep`). */
internal fun prepareUiState(m: PrepareModel): PrepareUiState {
    val name = monthName(m.month.month)
    val base = PrepareUiState(loading = m.loading, title = "Prepara ${name.lowercase()}", label = "${name.uppercase()} ${m.month.year}")
    val form = m.form ?: return base.copy(unavailable = !m.loading)
    val prep = form.prep
    val errors = validateMonthPrep(prep, form.existing, form.today, form.lastReviewed)
    val live = errors.minByOrNull { it.ordinal }?.let(::prepErrorText)
    return base.copy(
        mantra = prep.mantra.orEmpty(),
        mantraHint = form.suggestion ?: MANTRA_HINT,
        goals = List(MONTH_GOALS) { prep.goals.getOrNull(it).orEmpty() },
        habits = prep.habits.map { PrepareHabitUi(it.habitId, it.draft.name, detail(it.draft), it.keep, isNew = false) } +
            prep.added.mapIndexed { i, d -> PrepareHabitUi(addedKey(i), d.name, detail(d), keep = true, isNew = true) },
        counter = prepCounterText(prep),
        crowded = isPrepCrowded(prep),
        canFinish = errors.isEmpty() && !m.saving && !m.stale && m.finished == null,
        stale = m.stale,
        error = m.writeError ?: live,
        editor = m.editor,
        finished = m.finished,
        // Sin tocar (o con `SALTAR`) queda la guardada: es la que se enseña.
        reflection = form.closing?.let { reflectionUi(it, prep.reflection ?: form.openedReflection) },
        reflectionStep = m.reflectionStep && form.closing != null,
        leadOptions = prepLeadCandidates(prep, form.existing, form.today).let { ids ->
            prep.habits.filter { it.habitId in ids }.map { LeadOptionUi(it.habitId, it.draft.name, it.habitId == prep.lead) }
        },
    )
}

private fun reflectionUi(closing: YearMonth, reflection: MonthReflection?) = ReflectionUi(
    label = "CIERRA ${monthName(closing.month).uppercase()}",
    values = mapOf(
        ReflectionField.FOCUS to reflection?.focus,
        ReflectionField.ENERGY to reflection?.energy,
        ReflectionField.PROGRESS to reflection?.progress,
    ),
    summary = reflectionLine(reflection) ?: "Sin reflexión.",
)

private fun detail(draft: HabitDraft): String = habitDetailText(draft) + (draft.startTime?.let { " · ${formatTime(it)}" } ?: "")

/** Qué decir si `LISTO` no se puede guardar, y cuál es la siguiente acción. */
internal fun prepErrorText(error: MonthPrepError): String = when (error) {
    MonthPrepError.MONTH_NOT_PREPARABLE -> "Ese mes ya no se prepara. Vuelve a Mes."
    MonthPrepError.STALE -> "El mes ya se preparó después. Vuelve a abrirlo."
    MonthPrepError.MANTRA_TOO_LONG -> "El mantra es largo. Acórtalo."
    MonthPrepError.GOAL_TOO_LONG -> "Un objetivo es largo. Acórtalo."
    MonthPrepError.TOO_MANY_GOALS -> "Como mucho 3 objetivos."
    MonthPrepError.NO_HABITS -> "Deja al menos 1 hábito."
    MonthPrepError.INVALID_HABIT -> "Revisa la hoja de un hábito."
    MonthPrepError.DUPLICATE_NAME -> "Dos hábitos se llaman igual. Cambia uno."
    MonthPrepError.UNKNOWN_HABIT -> "Un hábito ya no está. Vuelve a abrirlo."
    MonthPrepError.REFLECTION_OUT_OF_RANGE -> "Cada valor va de 1 a 10."
    MonthPrepError.REFLECTION_NOT_ALLOWED -> "La reflexión es del mes que se cierra. Sáltala."
    MonthPrepError.UNKNOWN_LEAD -> "El protagonista ya no sigue. Elige otro."
}
