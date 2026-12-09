package com.isiteki.app.feature.onboarding

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.rules.DraftEditor
import com.isiteki.app.domain.rules.HabitCount
import com.isiteki.app.domain.rules.HabitDraft
import com.isiteki.app.domain.rules.HabitDraftError
import com.isiteki.app.domain.rules.OnboardingDraft
import com.isiteki.app.domain.rules.OnboardingError
import com.isiteki.app.domain.rules.OnboardingStep
import com.isiteki.app.domain.rules.canLeaveIdentity
import com.isiteki.app.domain.rules.finishOnboardingErrors
import com.isiteki.app.domain.rules.habitCount
import com.isiteki.app.domain.rules.habitCounterText
import com.isiteki.app.domain.rules.habitDetailText
import com.isiteki.app.domain.rules.habitsAndMinutes
import com.isiteki.app.domain.rules.habitsDueOn
import com.isiteki.app.domain.rules.hardModeExample
import com.isiteki.app.domain.rules.isValidBirthDate
import com.isiteki.app.domain.rules.lifeWeekText
import com.isiteki.app.domain.rules.titleKey
import com.isiteki.app.domain.rules.toInput
import com.isiteki.app.domain.rules.totalLifeWeeks
import com.isiteki.app.domain.rules.validateHabitDraft
import com.isiteki.app.domain.rules.weekOfLife
import com.isiteki.app.ui.components.EditorUi
import com.isiteki.app.ui.formatTime
import com.isiteki.app.ui.twoDigits
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

/** Estado efímero del onboarding: lo que no se guarda en el borrador. */
internal data class Transient(
    val showBoot: Boolean = false,
    val forward: Boolean = true,
    val notificationsGranted: Boolean = false,
    val saving: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null,
    val loadFailed: Boolean = false,
    /** El último autoguardado falló: lo escrito sigue en memoria y se reintenta en el siguiente cambio. */
    val draftSaveFailed: Boolean = false,
)

private val Placeholders = mapOf(
    Area.MIND to "Duermo 7 h y leo 20 libros al año",
    Area.BODY to "75 kg, corro 10 km sin parar",
    Area.CAREER to "Vivo de mi propio proyecto",
    Area.FAMILY to "Ceno sin móvil con los míos cada semana",
)

/** Errores de la hoja: los del hábito más el nombre repetido con otro de la lista. */
internal fun editorErrors(d: OnboardingDraft, editor: DraftEditor): Set<HabitDraftError> = buildSet {
    addAll(validateHabitDraft(editor.draft))
    val key = titleKey(editor.draft.name)
    if (key.isNotEmpty() && d.habits.any { it.id != editor.habitId && titleKey(it.draft.name) == key }) {
        add(HabitDraftError.DUPLICATE_NAME)
    }
}

/** Estado de pantalla del borrador [d] y del estado efímero [t] en el día [today]. */
internal fun render(d: OnboardingDraft, t: Transient, today: LocalDate): OnboardingUiState {
    val birth = d.birthDate?.takeIf { isValidBirthDate(it, today) }
    val total = totalLifeWeeks(d.lifeHorizonYears)
    val lifeWeek = birth?.let { weekOfLife(it, today) }
    val selected = d.selectedHabits.map { it.draft }
    val finishErrors = if (d.step == OnboardingStep.SUMMARY) finishOnboardingErrors(d.toInput(), today) else emptySet()
    val canNext = when (d.step) {
        OnboardingStep.IDENTITY -> canLeaveIdentity(d.name, d.birthDate, today)
        OnboardingStep.HABITS -> habitCount(selected.size) != HabitCount.TOO_FEW
        OnboardingStep.SUMMARY -> finishErrors.isEmpty()
        else -> true
    }
    return OnboardingUiState(
        loading = false,
        showBoot = t.showBoot,
        step = d.step,
        forward = t.forward,
        today = today,
        name = d.name,
        birthDate = d.birthDate,
        birthLabel = d.birthDate?.let(::dateLabel),
        lifeWeek = lifeWeek,
        totalWeeks = total,
        horizonYears = d.lifeHorizonYears,
        futureSelf = d.futureSelf.map { FutureSelfUi(it.area, it.phrase, Placeholders.getValue(it.area), it.goalHours) },
        habits = d.habits.map { DraftHabitUi(it.id, it.draft.name, habitDetailText(it.draft), it.draft.type, it.selected) },
        habitCounter = habitCounterText(selected),
        reviewTime = d.reviewTime,
        eveningTime = d.eveningTime,
        notificationsGranted = t.notificationsGranted,
        hardMode = d.hardMode,
        hardModeExample = hardModeExample(d.hardMode, lifeWeek, total, habitsDueOn(selected, today)),
        summary = summary(d, lifeWeek, total, selected, t.notificationsGranted),
        canNext = canNext && !t.saving,
        canSkip = d.step == OnboardingStep.FUTURE_SELF,
        primaryLabel = when (d.step) {
            OnboardingStep.PARTNER -> "VINCULAR MÁS TARDE"
            OnboardingStep.SUMMARY -> "EMPEZAR"
            else -> "SIGUIENTE"
        },
        editor = d.editor?.let { EditorUi(it.habitId, it.draft, editorErrors(d, it), canArchive = false) },
        saving = t.saving,
        finished = t.finished,
        // En el resumen se dice por qué EMPEZAR está apagado (p. ej., al volver de «editar» con 2 hábitos).
        error = t.error
            ?: finishErrors.takeIf { it.isNotEmpty() }?.let(::messageFor)
            ?: if (t.draftSaveFailed) "No se pudo guardar el borrador. Se reintenta en el siguiente cambio." else null,
    )
}

private fun summary(
    d: OnboardingDraft,
    lifeWeek: Int?,
    total: Int,
    selected: List<HabitDraft>,
    notifications: Boolean,
): List<SummaryBlock> = listOf(
    SummaryBlock(
        OnboardingStep.IDENTITY,
        listOfNotNull(
            d.name.trim(),
            d.birthDate?.let { "nacido el ${dateLabel(it)}" },
            lifeWeek?.let { lifeWeekText(it, total).replaceFirstChar(Char::lowercase) },
        ).joinToString(" · "),
    ),
    SummaryBlock(OnboardingStep.FUTURE_SELF, "Yo futuro: ${d.futureSelf.count { it.phrase.isNotBlank() }} de 4 áreas definidas"),
    SummaryBlock(OnboardingStep.HABITS, "${habitsAndMinutes(selected)} al día"),
    SummaryBlock(
        OnboardingStep.SCHEDULE,
        "Mañana ${formatTime(d.reviewTime)} · Noche ${formatTime(d.eveningTime)} · " +
            if (notifications) "avisos activados" else "avisos desactivados",
    ),
    SummaryBlock(OnboardingStep.HARD_MODE, "Modo duro: ${if (d.hardMode) "activado" else "desactivado"}"),
    SummaryBlock(OnboardingStep.PARTNER, "Compañero: pendiente"),
)

internal fun messageFor(errors: Set<OnboardingError>): String = when {
    OnboardingError.NAME_EMPTY in errors -> "Falta tu nombre."
    OnboardingError.BIRTH_DATE_INVALID in errors -> "Revisa tu fecha de nacimiento."
    OnboardingError.NO_HABITS in errors || OnboardingError.TOO_FEW_HABITS in errors -> "Elige al menos 3 hábitos."
    OnboardingError.DUPLICATE_TITLE in errors -> "Hay dos hábitos con el mismo nombre."
    else -> "Revisa los datos."
}

/** `01/01/2000`. */
private fun dateLabel(date: LocalDate): String = "${twoDigits(date.day)}/${twoDigits(date.month.number)}/${date.year}"
