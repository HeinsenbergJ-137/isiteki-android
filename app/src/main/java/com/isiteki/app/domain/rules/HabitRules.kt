package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Alta y edición de hábitos (hoja de la Fase 3, §3.7). Funciones puras.

/** Máximo de caracteres del nombre de un hábito. */
const val HABIT_NAME_MAX = 40

/**
 * Lo que se edita en la hoja de un hábito.
 *
 * @param startTime hora por defecto («Hora (opcional)»), `null` = sin hora (D-028).
 */
data class HabitDraft(
    val name: String,
    val area: Area,
    val type: HabitType,
    val minutes: Int,
    val cadence: Cadence,
    val startTime: LocalTime? = null,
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

    /** Ya hay otro hábito con el mismo nombre ([titleKey]). Lo comprueba quien conoce la lista. */
    DUPLICATE_NAME,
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

/** La hoja de edición de [item] tal como está vigente en [date] (con su pendiente si ya vale, [habitOn]). */
fun draftOf(item: HabitWithSchedules, date: LocalDate): HabitDraft {
    val habit = habitOn(item.habit, date)
    return HabitDraft(
        name = habit.title,
        area = habit.area,
        type = habit.type,
        minutes = habit.minutes,
        cadence = scheduleOn(item.schedules, maxOf(date, habit.createdOn))?.cadence ?: EVERY_DAY,
        startTime = habit.startTime,
    )
}

/** Hábito de una plantilla o de un escenario de prueba. */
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
