package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

// Alta y edición de hábitos (hoja de la Fase 3, §3.7). Funciones puras.

/** Máximo de caracteres del nombre de un hábito. */
const val HABIT_NAME_MAX = 40

/** Lo que se edita en la hoja de un hábito. */
data class HabitDraft(
    val name: String,
    val area: Area,
    val type: HabitType,
    val minutes: Int,
    val cadence: Cadence,
)

/** Valores por defecto al añadir: Mente, Me gustaría, 30 min, todos los días. */
val NEW_HABIT_DEFAULTS = HabitDraft(
    name = "",
    area = Area.MIND,
    type = HabitType.ASPIRATIONAL,
    minutes = SIZE_MEDIUM_MINUTES,
    cadence = EVERY_DAY,
)

enum class HabitDraftError {
    NAME_EMPTY,
    NAME_TOO_LONG,
    MINUTES_OUT_OF_RANGE,
    INVALID_CADENCE,
}

/** Errores de la hoja; vacío si se puede guardar. El nombre se mide normalizado ([normalizeTitle]). */
fun validateHabitDraft(draft: HabitDraft): Set<HabitDraftError> = buildSet {
    val name = normalizeTitle(draft.name)
    if (name.isEmpty()) add(HabitDraftError.NAME_EMPTY)
    if (name.length > HABIT_NAME_MAX) add(HabitDraftError.NAME_TOO_LONG)
    if (!isValidHabitMinutes(draft.minutes)) add(HabitDraftError.MINUTES_OUT_OF_RANGE)
    if (!isValidCadence(draft.cadence)) add(HabitDraftError.INVALID_CADENCE)
}

/** Lo que admite el campo del nombre mientras se escribe: 1 línea, NFC y como mucho [HABIT_NAME_MAX]. */
fun habitNameInput(raw: String): String =
    java.text.Normalizer.normalize(raw.replace('\n', ' '), java.text.Normalizer.Form.NFC).take(HABIT_NAME_MAX)

/** La hoja de edición de [item] tal como está vigente en [date]. */
fun draftOf(item: HabitWithSchedules, date: LocalDate): HabitDraft = HabitDraft(
    name = item.habit.title,
    area = item.habit.area,
    type = item.habit.type,
    minutes = item.habit.minutes,
    cadence = scheduleOn(item.schedules, maxOf(date, item.habit.createdOn))?.cadence ?: EVERY_DAY,
)

/** Hábito del perfil de prueba o de una plantilla. */
data class HabitSeed(
    val name: String,
    val area: Area,
    val type: HabitType,
    val minutes: Int,
    val cadence: Cadence,
) {
    fun toDraft() = HabitDraft(name, area, type, minutes, cadence)
}

/** Lunes a viernes. */
val WORKDAYS: Cadence = Cadence.Days(
    setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
)

/** Perfil de prueba mientras no exista el onboarding nuevo (Fase 3, §2). */
object DemoProfile {
    const val NAME = "Jesús"
    val BIRTH_DATE = LocalDate(2000, 1, 1)

    val HABITS: List<HabitSeed> = listOf(
        HabitSeed("Planificar el día", Area.MIND, HabitType.NON_NEGOTIABLE, 10, EVERY_DAY),
        HabitSeed("Entrenar", Area.BODY, HabitType.ASPIRATIONAL, 45, WORKDAYS),
        HabitSeed("Trabajo profundo 2 h", Area.CAREER, HabitType.NON_NEGOTIABLE, 120, WORKDAYS),
        HabitSeed("Llamar a mamá", Area.FAMILY, HabitType.ASPIRATIONAL, 30, Cadence.TimesPerWeek(2)),
    )
}
