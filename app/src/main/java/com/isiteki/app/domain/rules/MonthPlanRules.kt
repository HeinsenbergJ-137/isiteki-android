package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthGoal
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.MonthReflection
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plusMonth
import kotlinx.datetime.yearMonth

// «Prepara el mes» y plan del mes (D-031). Funciones puras: `today` siempre es parámetro.

/** Máximo de grafemas del mantra del mes. */
const val MANTRA_MAX = 40

/** Máximo de grafemas de cada objetivo del mes. */
const val MONTH_GOAL_MAX = 60

/** Objetivos del mes: como mucho 3. */
const val MONTH_GOALS = 3

/** Desde este día del mes se ofrece preparar el mes siguiente. */
const val PREPARE_FROM_DAY = 25

/** Hasta este día del mes (incluido) se ofrece preparar el mes en curso. */
const val PREPARE_UNTIL_DAY = 7

/**
 * Mes que toca preparar en [today]: el siguiente desde el día [PREPARE_FROM_DAY], el en curso del 1
 * al [PREPARE_UNTIL_DAY] y ninguno el resto del mes (D-031).
 */
fun prepareTarget(today: LocalDate): YearMonth? = when {
    today.day >= PREPARE_FROM_DAY -> today.yearMonth.plusMonth()
    today.day <= PREPARE_UNTIL_DAY -> today.yearMonth
    else -> null
}

/** Si [month] ya se preparó (`LISTO` en «Prepara el mes»). Un plan con solo el mantra no cuenta. */
fun isPrepared(month: YearMonth, plans: Collection<MonthPlan>): Boolean =
    plans.any { it.month == month && it.preparedAtMillis != null }

/**
 * Mes que Mes ofrece preparar (`PREPARA <MES> ›`) en [today], o `null` si no toca o ya está
 * preparado. Nunca es obligatorio (D-031).
 */
fun prepareMonthOffer(today: LocalDate, plans: Collection<MonthPlan>): YearMonth? =
    prepareTarget(today)?.takeIf { !isPrepared(it, plans) }

/**
 * Primer día en que valen los cambios al preparar [month] en [today], o `null` si ese mes no se
 * puede preparar (solo el en curso y el siguiente):
 * - mes siguiente: el día 1 de ese mes;
 * - mes en curso: hoy, como cualquier edición (`firstEditableDate`: nunca un día ya cerrado por una
 *   revisión, D-003).
 * En los dos casos nunca antes del primer día editable: nada reescribe el pasado.
 */
fun monthPlanStart(month: YearMonth, today: LocalDate, lastReviewedDate: LocalDate?): LocalDate? {
    val editable = firstEditableDate(today, lastReviewedDate)
    return when (month) {
        today.yearMonth -> editable
        today.yearMonth.plusMonth() -> maxOf(month.firstDay, editable)
        else -> null
    }
}

/** Hábito de la lista de «Prepara el mes»: `SIGUE` ([keep]) o `FUERA`, con su hoja ([draft]). */
data class MonthHabitChoice(
    val habitId: String,
    val keep: Boolean,
    val draft: HabitDraft,
)

/**
 * Lo que se deja en «Prepara el mes» al pulsar `LISTO`.
 *
 * @param goals hasta [MONTH_GOALS] textos; los vacíos o `null` dejan su hueco libre.
 * @param habits los hábitos activos, cada uno con `SIGUE`/`FUERA` y su hoja.
 * @param added hábitos nuevos (`+ AÑADIR`).
 * @param openedPreparedAt `prepared_at` del plan de [month] al abrir el formulario (`null` si no
 * estaba preparado): la versión que se edita. Si al guardar ya es otra, el formulario está caducado
 * o es un reintento de un `LISTO` que sí se guardó (`prepVersionCheck`).
 */
data class MonthPrep(
    val month: YearMonth,
    val mantra: String?,
    val goals: List<String?>,
    val habits: List<MonthHabitChoice>,
    val added: List<HabitDraft> = emptyList(),
    val openedPreparedAt: Long? = null,
    /**
     * Reflexión del mes que se cierra ([reflectionMonth], D-039). `null` (`SALTAR`): no se toca la
     * guardada. Una vacía (todo desmarcado y `SIGUIENTE`) la borra (Codex 8.2, hallazgo 4).
     */
    val reflection: MonthReflection? = null,
    /** Mes que se cerraba al abrir el formulario: reconoce un reintento ya pasado el día 1 (Codex 8.2, hallazgo 2). */
    val closing: YearMonth? = null,
    /** Hábito protagonista de [month] (D-039): uno de [prepLeadCandidates], o `null`. */
    val lead: String? = null,
    /**
     * Protagonista al abrir el formulario. Si [lead] sigue igual, `LISTO` conserva el vigente (pudo
     * cambiarse en Mes mientras tanto); si los dos cambiaron a valores distintos, `STALE` (Codex 8.2, hallazgo 1).
     */
    val openedLead: String? = null,
) {
    /** El usuario cambió el protagonista en este formulario. */
    val leadChanged: Boolean get() = lead != openedLead
}

enum class MonthPrepError {
    /** Hoy no toca preparar ese mes ([prepareTarget]): p. ej., un formulario del 7 guardado el 8. */
    MONTH_NOT_PREPARABLE,

    /** El mes se preparó otra vez después de abrir este formulario: hay que volver a abrirlo. */
    STALE,
    MANTRA_TOO_LONG,
    GOAL_TOO_LONG,
    TOO_MANY_GOALS,

    /** Ningún hábito sigue ni se añade: bloquea `LISTO`. */
    NO_HABITS,

    /** La hoja de algún hábito no es válida (`validateHabitDraft`). */
    INVALID_HABIT,

    /** Dos hábitos que siguen se llamarían igual ([titleKey], D-027). */
    DUPLICATE_NAME,

    /** Un hábito de la lista no existe o ya estaba archivado antes de que valgan los cambios. */
    UNKNOWN_HABIT,

    /** Algún valor de la reflexión está fuera de 1 a 10. */
    REFLECTION_OUT_OF_RANGE,

    /** Hay reflexión, pero no se está cerrando ningún mes ([reflectionMonth]). */
    REFLECTION_NOT_ALLOWED,

    /** El protagonista no es un hábito que sigue este mes. */
    UNKNOWN_LEAD,
}

/** Si [text] (ya en una línea) pasa de [max] grafemas. */
private fun exceeds(text: String?, max: Int): Boolean {
    val line = normalizeLine(text) ?: return false
    return takeGraphemes(line, max).length < line.length
}

/** Una línea: espacios y saltos colapsados, sin espacios en los bordes; `null` si queda vacía. */
fun normalizeLine(text: String?): String? = text?.replace(Regex("\\s+"), " ")?.trim()?.ifEmpty { null }

/** Lo que admite el campo del mantra mientras se escribe: 1 línea y como mucho [MANTRA_MAX] grafemas. */
fun mantraInput(raw: String): String = takeGraphemes(raw.replace(Regex("[\\r\\n]"), " "), MANTRA_MAX)

/** Lo que admite el campo de un objetivo mientras se escribe: 1 línea y como mucho [MONTH_GOAL_MAX]. */
fun monthGoalInput(raw: String): String = takeGraphemes(raw.replace(Regex("[\\r\\n]"), " "), MONTH_GOAL_MAX)

/** Si el mantra cabe ([MANTRA_MAX] grafemas una vez normalizado). Vacío vale: es opcional. */
fun isValidMantra(text: String?): Boolean = !exceeds(text, MANTRA_MAX)

/**
 * Errores de [prep] contra los hábitos [existing] (archivados incluidos); vacío si se puede guardar.
 * Solo se prepara el mes que toca hoy ([prepareTarget]). Los nombres que se comparan son los de los
 * hábitos que siguen, los nuevos y los activos que no estén en la lista (con su nombre en el día en
 * que valen los cambios).
 */
fun validateMonthPrep(
    prep: MonthPrep,
    existing: List<HabitWithSchedules>,
    today: LocalDate,
    lastReviewedDate: LocalDate?,
): Set<MonthPrepError> = buildSet {
    // Se revalida con el hoy de AHORA: un formulario abierto el 7 y guardado el 8 ya no vale.
    val from = monthPlanStart(prep.month, today, lastReviewedDate)?.takeIf { prepareTarget(today) == prep.month }
    if (from == null) add(MonthPrepError.MONTH_NOT_PREPARABLE)
    if (exceeds(prep.mantra, MANTRA_MAX)) add(MonthPrepError.MANTRA_TOO_LONG)
    if (prep.goals.size > MONTH_GOALS) add(MonthPrepError.TOO_MANY_GOALS)
    if (prep.goals.any { exceeds(it, MONTH_GOAL_MAX) }) add(MonthPrepError.GOAL_TOO_LONG)
    val byId = existing.associateBy { it.habit.id }
    val available = { item: HabitWithSchedules -> from == null || item.habit.archivedOn?.let { it >= from } ?: true }
    if (prep.habits.any { byId[it.habitId]?.let(available) != true }) add(MonthPrepError.UNKNOWN_HABIT)
    val kept = preparedDrafts(prep)
    if (kept.isEmpty()) add(MonthPrepError.NO_HABITS)
    if (kept.any { validateHabitDraft(it).isNotEmpty() }) add(MonthPrepError.INVALID_HABIT)
    // Las altas que ya creó este mismo formulario (reintento) no chocan consigo mismas.
    val listed = prep.habits.map { it.habitId }.toSet() + newHabitIds(prep)
    val others = existing.filter { it.habit.id !in listed && it.habit.archivedOn == null }
        .map { habitOn(it.habit, from ?: today).title }
    if (hasDuplicateTitles(kept.map { it.name } + others)) add(MonthPrepError.DUPLICATE_NAME)
    val reflection = prep.reflection?.takeUnless { it.isEmpty }
    if (reflection != null && !isValidReflection(reflection)) add(MonthPrepError.REFLECTION_OUT_OF_RANGE)
    if (reflection != null && reflectionMonth(prep.month, today) == null) add(MonthPrepError.REFLECTION_NOT_ALLOWED)
    if (prep.leadChanged && prep.lead != null && prep.lead !in prepLeadCandidates(prep, existing, today)) add(MonthPrepError.UNKNOWN_LEAD)
}

/**
 * Hábitos que se pueden elegir protagonista en [prep]: los que siguen y existen algún día de su mes
 * ([canLead]) tal como los deja el formulario (`SIGUE` deshace un archivo que aún no vale). Una alta
 * posterior a todo el mes no vale (Codex 8.2, hallazgo 3).
 */
fun prepLeadCandidates(prep: MonthPrep, existing: List<HabitWithSchedules>, today: LocalDate): List<String> {
    val byId = existing.associateBy { it.habit.id }
    return prep.habits.filter { it.keep }.mapNotNull { choice ->
        val item = byId[choice.habitId] ?: return@mapNotNull null
        choice.habitId.takeIf { canLead(item.copy(habit = item.habit.copy(archivedOn = null)), prep.month, today) }
    }
}

/** Si el mantra y los objetivos de [month] se pueden tocar en [today]: solo los del mes en curso. */
fun isMonthPlanEditable(month: YearMonth, today: LocalDate): Boolean = month == today.yearMonth

/**
 * Plan de [MonthPrep.month] tras `LISTO`: mantra y objetivos normalizados, cada objetivo en su hueco
 * y marcado como logrado solo si ya lo estaba con el mismo texto. [nowMillis] queda en `prepared_at`.
 */
fun preparedPlan(current: MonthPlan?, prep: MonthPrep, nowMillis: Long): MonthPlan = MonthPlan(
    month = prep.month,
    mantra = normalizeLine(prep.mantra),
    goals = prep.goals.take(MONTH_GOALS).mapIndexedNotNull { slot, raw ->
        normalizeLine(raw)?.let { text ->
            MonthGoal(slot, text, done = current?.goals?.any { it.slot == slot && it.text == text && it.done } == true)
        }
    },
    preparedAtMillis = nowMillis,
    // La reflexión de este mes se escribe al cerrarlo, no al prepararlo: se conserva la que hubiera.
    reflection = current?.reflection,
    // Sin tocarlo en el formulario se conserva el vigente, que pudo elegirse en Mes después de abrirlo.
    leadHabitId = if (prep.leadChanged) prep.lead else current?.leadHabitId,
)

/** [current] (o un plan vacío de [month]) con el mantra [mantra] normalizado; `null` lo quita. */
fun planWithMantra(current: MonthPlan?, month: YearMonth, mantra: String?): MonthPlan =
    (current ?: MonthPlan(month)).copy(mantra = normalizeLine(mantra))

/** [current] con el objetivo [slot] logrado o no; `null` si ese hueco no tiene objetivo. */
fun planWithGoalDone(current: MonthPlan?, slot: Int, done: Boolean): MonthPlan? {
    if (current == null || current.goals.none { it.slot == slot }) return null
    return current.copy(goals = current.goals.map { if (it.slot == slot) it.copy(done = done) else it })
}

// ---- Reflexión del mes (idea 12, D-039) ----

/** Valor mínimo y máximo de Foco, Energía y Avance. */
const val REFLECTION_MIN = 1
const val REFLECTION_MAX = 10

/** Si cada valor de [reflection] es `null` o está entre [REFLECTION_MIN] y [REFLECTION_MAX]. */
fun isValidReflection(reflection: MonthReflection?): Boolean =
    reflection == null ||
        listOf(reflection.focus, reflection.energy, reflection.progress).all { it == null || it in REFLECTION_MIN..REFLECTION_MAX }

/**
 * Mes que se cierra al preparar [month] en [today] y en el que se escribe la reflexión: el mes en
 * curso, solo cuando se prepara el siguiente (del día [PREPARE_FROM_DAY] a fin de mes). Preparar el
 * mes en curso (del 1 al [PREPARE_UNTIL_DAY]) no ofrece reflexión (D-039): `null`.
 */
fun reflectionMonth(month: YearMonth, today: LocalDate): YearMonth? =
    today.yearMonth.takeIf { prepareTarget(today) == month && month == today.yearMonth.plusMonth() }

/** [current] (o un plan vacío de [month]) con la reflexión [reflection]; una vacía (o `null`) la quita. */
fun planWithReflection(current: MonthPlan?, month: YearMonth, reflection: MonthReflection?): MonthPlan =
    (current ?: MonthPlan(month)).copy(reflection = reflection?.takeUnless { it.isEmpty })

/** `[FOCO 7 · ENERGÍA 5 · AVANCE 8]`; un valor sin escribir sale como `—`. `null` sin reflexión. */
fun reflectionLine(reflection: MonthReflection?): String? {
    val r = reflection?.takeUnless { it.isEmpty } ?: return null
    fun v(n: Int?) = n?.toString() ?: "—"
    return "[FOCO ${v(r.focus)} · ENERGÍA ${v(r.energy)} · AVANCE ${v(r.progress)}]"
}
