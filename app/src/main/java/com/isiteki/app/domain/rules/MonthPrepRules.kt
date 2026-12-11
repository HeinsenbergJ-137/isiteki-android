package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MonthPlan
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth

// Qué escribe `LISTO` en «Prepara el mes» y con qué se abre el formulario (D-031). Funciones puras:
// `today` siempre es parámetro.

/** Hábito nuevo de «Prepara el mes»: se crea con id [id], alta [createdOn] y su primera versión desde ese día. */
data class NewHabitPlan(val id: String, val draft: HabitDraft, val createdOn: LocalDate)

/** Ids de las altas de [prep] ([prepHabitId]): los mismos en cada reintento del mismo formulario. */
fun newHabitIds(prep: MonthPrep): List<String> =
    prep.added.mapIndexed { i, d -> prepHabitId(prep.month, prep.openedPreparedAt, i, normalizeTitle(d.name)) }

/**
 * Lo que hay que escribir al pulsar `LISTO` (D-031). El repositorio lo persiste tal cual en una
 * transacción.
 *
 * @param from día desde el que valen los cambios ([monthPlanStart]).
 * @param created altas que aún no existen (un reintento no las repite).
 * @param updated hábitos que cambian, con sus valores finales (solo los que cambian).
 * @param schedules versiones de programación nuevas (D-002), una como mucho por hábito.
 */
data class MonthPlanChanges(
    val from: LocalDate,
    val created: List<NewHabitPlan>,
    val updated: List<Habit>,
    val schedules: List<HabitSchedule>,
) {
    /** Si no hay nada que escribir en los hábitos. */
    val isEmpty: Boolean get() = created.isEmpty() && updated.isEmpty() && schedules.isEmpty()
}

/**
 * Cuándo valen los cambios de «Prepara el mes» (D-031, especificación de la Fase 6 §3):
 * - Si [MonthPlanChanges.from] es posterior a hoy (el mes siguiente, o el en curso con hoy ya
 *   cerrado): altas con alta ese día; `FUERA` = archivo ese día; días = versión nueva desde ese día
 *   (D-002); nombre, área, tipo, minutos y hora quedan como **pendiente** con solo los campos que
 *   cambian ([pendingChange]), que cada fecha resuelve con [habitOn].
 * - Si es hoy: todo vale ya, como guardar la hoja normal ([habitAfterEdit]).
 * Un hábito cuya alta aún no ha llegado se cambia directamente: no tiene pasado. Nada reescribe el
 * pasado: los días anteriores a `from` conservan versiones, registros, valores y horas.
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
    val byId = existing.associateBy { it.habit.id }
    val updated = mutableListOf<Habit>()
    val schedules = mutableListOf<HabitSchedule>()
    prep.habits.forEach { choice ->
        val item = byId.getValue(choice.habitId)
        val habit = changedHabit(item.habit, choice, from, today)
        if (!sameEffect(habit, item.habit, today, from)) updated += habit
        if (choice.keep) newVersion(item, choice.draft, from)?.let { schedules += it }
    }
    val created = prep.added.zip(newHabitIds(prep)) { draft, id -> NewHabitPlan(id, draft, from) }
    return MonthPlanChanges(
        from = from,
        created = created.filter { it.id !in byId },
        updated = updated,
        schedules = schedules,
    )
}

/** El hábito tras `SIGUE`/`FUERA` y su hoja, con los cambios en su sitio (ya o pendientes). */
private fun changedHabit(habit: Habit, choice: MonthHabitChoice, from: LocalDate, today: LocalDate): Habit {
    if (!choice.keep) {
        // Un archivo que ya vale antes no se mueve; si no, vale desde `from` (o desde el alta futura).
        val archive = habit.archivedOn?.takeIf { it <= from } ?: maxOf(from, habit.createdOn)
        return habit.copy(archivedOn = archive)
    }
    val d = choice.draft
    // SIGUE deshace un `FUERA` que aún no vale (validado: no hay archivo anterior a `from`).
    val revived = habit.copy(archivedOn = null)
    return when {
        // Sin pasado: se cambia directamente.
        habit.createdOn >= from -> revived.copy(
            title = normalizeTitle(d.name),
            area = d.area,
            type = d.type,
            minutes = d.minutes,
            startTime = d.startTime,
            pending = null,
        )
        from <= today -> habitAfterEdit(revived, d, today)
        else -> {
            // Un pendiente que ya vale se consolida; uno que aún no, lo sustituye este (el borrador
            // se abrió con sus valores, `monthPrepDraft`).
            val due = habit.pending?.takeIf { it.from <= today }
            val base = if (due != null) habitOn(revived, today) else revived.copy(pending = null)
            base.copy(pending = pendingChange(base, d, from))
        }
    }
}

/** Versión nueva si los días cambian desde `from` (o desde el alta futura), o `null` (D-002). */
private fun newVersion(item: HabitWithSchedules, draft: HabitDraft, from: LocalDate): HabitSchedule? {
    val at = maxOf(from, item.habit.createdOn)
    if (scheduleOn(item.schedules, at)?.cadence == draft.cadence) return null
    return reschedule(item.schedules, item.habit.id, draft.cadence, at).single { it.effectiveFrom == at }
}

/** Cómo es un `LISTO` respecto a lo ya guardado ([prepVersionCheck]). */
enum class PrepVersion {
    /** Se abrió sobre la versión vigente: se guarda. */
    FRESH,

    /** Repite un `LISTO` que ya se guardó tal cual: no se escribe nada y se da por bueno. */
    RETRY,

    /** El mes se preparó otra vez después de abrir este formulario: se rechaza ([MonthPrepError.STALE]). */
    STALE,
}

/**
 * Si [prep] se puede guardar sobre el plan [current] (D-031). Si el formulario se abrió sobre otra
 * versión ([MonthPrep.openedPreparedAt]), solo vale como reintento: sus [changes] (calculados sobre
 * [existing], lo ya guardado) están vacíos, el plan resultante es el mismo y cada alta guardada con
 * su id determinista es la del formulario ([addedMatchStored]). Si no, está caducado.
 */
fun prepVersionCheck(
    prep: MonthPrep,
    current: MonthPlan?,
    changes: MonthPlanChanges,
    existing: List<HabitWithSchedules>,
    ending: MonthPlan? = null,
): PrepVersion {
    if (current?.preparedAtMillis == prep.openedPreparedAt) {
        // El protagonista cambió en el formulario y también en Mes, a otro: no se pisa (Codex 8.2, hallazgo 1).
        val vigente = current?.leadHabitId
        val clash = prep.leadChanged && vigente != prep.openedLead && vigente != prep.lead
        return if (clash) PrepVersion.STALE else PrepVersion.FRESH
    }
    val same = current != null && preparedPlan(current, prep, 0L).copy(preparedAtMillis = current.preparedAtMillis) == current
    // La reflexión del formulario ya guardada tal cual en el mes que se cerraba ([ending], D-039).
    val reflectionStored = prep.reflection == null || ending?.reflection == prep.reflection.takeUnless { it.isEmpty }
    return if (same && reflectionStored && changes.isEmpty && addedMatchStored(prep, existing)) PrepVersion.RETRY else PrepVersion.STALE
}

/**
 * Si cada alta de [prep] está guardada con su id ([newHabitIds]) y con los mismos valores en su alta:
 * nombre, área, tipo, minutos, hora y días. Dos formularios abiertos sobre la misma versión con un
 * alta del mismo nombre en la misma posición dan el mismo id: sin esto, el segundo pasaría por
 * reintento y perdería sus valores en silencio (Codex, segunda pasada 1).
 */
internal fun addedMatchStored(prep: MonthPrep, existing: List<HabitWithSchedules>): Boolean {
    val byId = existing.associateBy { it.habit.id }
    return prep.added.zip(newHabitIds(prep)).all { (draft, id) ->
        val stored = byId[id] ?: return@all false
        draftOf(stored, stored.habit.createdOn) == draft.copy(name = normalizeTitle(draft.name))
    }
}

/**
 * Formulario de «Prepara el mes» de [month] tal como se abre en [today] (D-031): el mantra y los
 * objetivos ya guardados de [plan], y los hábitos que siguen vivos el día en que valdrían los
 * cambios, con lo ya preparado para ese día (altas, `FUERA`, días y pendientes: [draftOf] en esa
 * fecha). `null` si hoy no toca preparar [month]. Con [ending] (el plan del mes que se cierra,
 * [reflectionMonth]) se abre con su reflexión, y el protagonista ya elegido si sigue en la lista.
 */
fun monthPrepDraft(
    month: YearMonth,
    existing: List<HabitWithSchedules>,
    plan: MonthPlan?,
    today: LocalDate,
    lastReviewedDate: LocalDate?,
    ending: MonthPlan? = null,
): MonthPrep? {
    if (prepareTarget(today) != month) return null
    val from = monthPlanStart(month, today, lastReviewedDate) ?: return null
    val listed = existing.filter { it.habit.archivedOn?.let { a -> a >= from } ?: true }.sortedWith(habitOrder)
    val habits = listed.map { item ->
        MonthHabitChoice(item.habit.id, keep = item.habit.archivedOn?.let { it > from } ?: true, draft = draftOf(item, from))
    }
    val closing = reflectionMonth(month, today)
    val base = MonthPrep(
        month = month,
        mantra = plan?.mantra,
        goals = (0 until MONTH_GOALS).map { slot -> plan?.goals?.firstOrNull { it.slot == slot }?.text },
        habits = habits,
        openedPreparedAt = plan?.preparedAtMillis,
        reflection = ending?.reflection?.takeIf { closing == ending.month },
        closing = closing,
    )
    val lead = plan?.leadHabitId?.takeIf { it in prepLeadCandidates(base, existing, today) }
    return base.copy(lead = lead, openedLead = lead)
}

/**
 * Si [prep], rechazado solo porque su reflexión ya no cabe (`REFLECTION_NOT_ALLOWED`: se guardó el 31
 * y se reenvía el 1), es la repetición exacta de un `LISTO` ya guardado: plan, cambios, altas y la
 * reflexión en [ending] (el plan de [MonthPrep.closing]). Entonces se da por bueno sin escribir nada
 * (Codex 8.2, hallazgo 2). Una reflexión distinta nunca toca el mes cerrado.
 */
fun isRetryAfterClosing(
    prep: MonthPrep,
    current: MonthPlan?,
    existing: List<HabitWithSchedules>,
    today: LocalDate,
    lastReviewedDate: LocalDate?,
    ending: MonthPlan?,
): Boolean {
    if (prep.closing == null || prep.reflection == null) return false
    val bare = prep.copy(reflection = null)
    if (validateMonthPrep(bare, existing, today, lastReviewedDate).isNotEmpty()) return false
    val changes = monthPlanChanges(bare, existing, today, lastReviewedDate)
    return prepVersionCheck(prep, current, changes, existing, ending) == PrepVersion.RETRY
}

/** Hábitos que quedan tras `LISTO`: los que siguen ([MonthHabitChoice.keep]) y los nuevos. */
fun preparedDrafts(prep: MonthPrep): List<HabitDraft> = prep.habits.filter { it.keep }.map { it.draft } + prep.added

/** Contador de «Tus hábitos»: `5 hábitos · 2 h 40 min de media al día`, la misma cuenta del onboarding ([habitLoadText]). */
fun prepCounterText(prep: MonthPrep): String = habitLoadText(preparedDrafts(prep))

/** Más de [ONBOARDING_SUGGESTED_MAX_HABITS] hábitos: se avisa en gris, sin bloquear `LISTO`. */
fun isPrepCrowded(prep: MonthPrep): Boolean = preparedDrafts(prep).size > ONBOARDING_SUGGESTED_MAX_HABITS

/** Mantra que se sugiere (en gris) al preparar: el del mes en curso de [today], si tiene. */
fun mantraSuggestion(plans: Collection<MonthPlan>, today: LocalDate): String? =
    plans.firstOrNull { it.month == today.yearMonth }?.mantra
