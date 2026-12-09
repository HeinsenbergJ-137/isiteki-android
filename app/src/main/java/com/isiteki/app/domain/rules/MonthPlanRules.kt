package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthGoal
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.PendingHabitChange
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
 */
data class MonthPrep(
    val month: YearMonth,
    val mantra: String?,
    val goals: List<String?>,
    val habits: List<MonthHabitChoice>,
    val added: List<HabitDraft> = emptyList(),
)

enum class MonthPrepError {
    /** No es el mes en curso ni el siguiente. */
    MONTH_NOT_PREPARABLE,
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
 * Los nombres que se comparan son los de los hábitos que siguen, los nuevos y los activos que no
 * estén en la lista.
 */
fun validateMonthPrep(
    prep: MonthPrep,
    existing: List<HabitWithSchedules>,
    today: LocalDate,
    lastReviewedDate: LocalDate?,
): Set<MonthPrepError> = buildSet {
    val from = monthPlanStart(prep.month, today, lastReviewedDate)
    if (from == null) add(MonthPrepError.MONTH_NOT_PREPARABLE)
    if (exceeds(prep.mantra, MANTRA_MAX)) add(MonthPrepError.MANTRA_TOO_LONG)
    if (prep.goals.size > MONTH_GOALS) add(MonthPrepError.TOO_MANY_GOALS)
    if (prep.goals.any { exceeds(it, MONTH_GOAL_MAX) }) add(MonthPrepError.GOAL_TOO_LONG)
    val byId = existing.associateBy { it.habit.id }
    val available = { item: HabitWithSchedules -> from == null || item.habit.archivedOn?.let { it >= from } ?: true }
    if (prep.habits.any { byId[it.habitId]?.let(available) != true }) add(MonthPrepError.UNKNOWN_HABIT)
    val kept = prep.habits.filter { it.keep }.map { it.draft } + prep.added
    if (kept.isEmpty()) add(MonthPrepError.NO_HABITS)
    if (kept.any { validateHabitDraft(it).isNotEmpty() }) add(MonthPrepError.INVALID_HABIT)
    val listed = prep.habits.map { it.habitId }.toSet()
    val others = existing.filter { it.habit.id !in listed && it.habit.archivedOn == null }.map { it.habit.title }
    if (hasDuplicateTitles(kept.map { it.name } + others)) add(MonthPrepError.DUPLICATE_NAME)
}

/** Hábito nuevo de «Prepara el mes»: se crea con alta [createdOn] y su primera versión desde ese día. */
data class NewHabitPlan(val draft: HabitDraft, val createdOn: LocalDate)

/**
 * Lo que hay que escribir al pulsar `LISTO` (D-031). El repositorio lo persiste tal cual en una
 * transacción.
 *
 * @param from día desde el que valen los cambios ([monthPlanStart]).
 * @param updated hábitos que cambian, con sus valores finales (solo los que cambian).
 * @param schedules versiones de programación nuevas (D-002), una como mucho por hábito.
 */
data class MonthPlanChanges(
    val from: LocalDate,
    val created: List<NewHabitPlan>,
    val updated: List<Habit>,
    val schedules: List<HabitSchedule>,
)

/**
 * Cuándo valen los cambios de «Prepara el mes» (D-031, especificación de la Fase 6 §3):
 * - **Mes siguiente**: todo empieza el día 1. Nuevos con alta el día 1 (no tocan ni suman antes);
 *   `FUERA` = archivo el día 1; días = nueva versión de programación desde el día 1 (D-002); área,
 *   tipo, minutos y hora, que no son historia, quedan como cambio pendiente ([PendingHabitChange])
 *   que se aplica el día 1 ([applyPendingChange]).
 * - **Mes en curso**: todo vale desde hoy ([monthPlanStart]), como editar un hábito ahora.
 * El nombre cambia al momento en los dos casos (no es historia ni cambia horas). Un hábito cuya alta
 * aún no ha llegado se cambia directamente: no tiene pasado. Nada reescribe el pasado: los días
 * anteriores a [MonthPlanChanges.from] conservan versiones, registros y horas.
 *
 * Exige un [prep] válido ([validateMonthPrep] vacío).
 */
fun monthPlanChanges(
    prep: MonthPrep,
    existing: List<HabitWithSchedules>,
    today: LocalDate,
    lastReviewedDate: LocalDate?,
): MonthPlanChanges {
    require(validateMonthPrep(prep, existing, today, lastReviewedDate).isEmpty()) { "«Prepara el mes» no válido" }
    val from = checkNotNull(monthPlanStart(prep.month, today, lastReviewedDate))
    val immediate = prep.month == today.yearMonth
    val byId = existing.associateBy { it.habit.id }
    val updated = mutableListOf<Habit>()
    val schedules = mutableListOf<HabitSchedule>()
    prep.habits.forEach { choice ->
        val item = byId.getValue(choice.habitId)
        val habit = changedHabit(item.habit, choice, from, immediate)
        if (habit != item.habit) updated += habit
        if (choice.keep) newVersion(item, choice.draft, from)?.let { schedules += it }
    }
    return MonthPlanChanges(
        from = from,
        created = prep.added.map { NewHabitPlan(it, from) },
        updated = updated,
        schedules = schedules,
    )
}

/** El hábito tras `SIGUE`/`FUERA` y su hoja, con los cambios en su sitio (ahora o pendientes). */
private fun changedHabit(habit: Habit, choice: MonthHabitChoice, from: LocalDate, immediate: Boolean): Habit {
    if (!choice.keep) {
        // Un archivo que ya vale antes no se mueve; si no, vale desde `from` (o desde el alta futura).
        val archive = habit.archivedOn?.takeIf { it <= from } ?: maxOf(from, habit.createdOn)
        return habit.copy(archivedOn = archive, pending = null)
    }
    val d = choice.draft
    // SIGUE deshace un `FUERA` que aún no vale (validado: no hay archivo anterior a `from`).
    val base = habit.copy(title = normalizeTitle(d.name), archivedOn = null)
    if (immediate || habit.createdOn >= from) {
        return base.copy(area = d.area, type = d.type, minutes = d.minutes, startTime = d.startTime, pending = null)
    }
    val target = PendingHabitChange(from, d.area, d.type, d.minutes, d.startTime)
    val unchanged = PendingHabitChange(from, habit.area, habit.type, habit.minutes, habit.startTime)
    return base.copy(pending = target.takeIf { it != unchanged })
}

/** Versión nueva si los días cambian desde `from` (o desde el alta futura), o `null` (D-002). */
private fun newVersion(item: HabitWithSchedules, draft: HabitDraft, from: LocalDate): HabitSchedule? {
    val at = maxOf(from, item.habit.createdOn)
    if (scheduleOn(item.schedules, at)?.cadence == draft.cadence) return null
    return reschedule(item.schedules, item.habit.id, draft.cadence, at).single { it.effectiveFrom == at }
}

/**
 * [habit] tal como vale en [date]: si su cambio pendiente ya ha llegado (`date >= from`), con área,
 * tipo, minutos y hora nuevos y sin pendiente; si no, igual (D-031).
 */
fun applyPendingChange(habit: Habit, date: LocalDate): Habit {
    val pending = habit.pending ?: return habit
    if (date < pending.from) return habit
    return habit.copy(
        area = pending.area,
        type = pending.type,
        minutes = pending.minutes,
        startTime = pending.startTime,
        pending = null,
    )
}

/** Hábitos de [habits] cuyo cambio pendiente ya vale en [today], ya aplicado: los que hay que guardar. */
fun duePendingChanges(habits: Collection<Habit>, today: LocalDate): List<Habit> =
    habits.filter { it.pending != null && it.pending.from <= today }.map { applyPendingChange(it, today) }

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
)

/** [current] (o un plan vacío de [month]) con el mantra [mantra] normalizado; `null` lo quita. */
fun planWithMantra(current: MonthPlan?, month: YearMonth, mantra: String?): MonthPlan =
    (current ?: MonthPlan(month)).copy(mantra = normalizeLine(mantra))

/** [current] con el objetivo [slot] logrado o no; `null` si ese hueco no tiene objetivo. */
fun planWithGoalDone(current: MonthPlan?, slot: Int, done: Boolean): MonthPlan? {
    if (current == null || current.goals.none { it.slot == slot }) return null
    return current.copy(goals = current.goals.map { if (it.slot == slot) it.copy(done = done) else it })
}
