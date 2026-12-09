package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.PendingHabitChange
import kotlinx.datetime.LocalDate

// Valores de un hábito resueltos por fecha (D-031). Un cambio preparado en «Prepara el mes» no se
// aplica reescribiendo la fila al arrancar: cada fecha lee lo que le toca. Así un registro de ayer
// congela los valores de ayer aunque hoy ya valga el cambio, y la única edición lógica (D-001) es la
// que hizo el usuario al prepararlo. Funciones puras.

/**
 * [habit] tal como vale en [date] (D-031): antes de `pending.from`, sus valores; desde ese día, con
 * los campos del pendiente encima (y sin pendiente). Título, área, tipo, minutos y hora.
 */
fun habitOn(habit: Habit, date: LocalDate): Habit {
    val p = habit.pending ?: return habit
    if (date < p.from) return habit
    return habit.copy(
        title = p.title ?: habit.title,
        area = p.area ?: habit.area,
        type = p.type ?: habit.type,
        minutes = p.minutes ?: habit.minutes,
        startTime = if (p.clearTime) null else p.startTime ?: habit.startTime,
        pending = null,
    )
}

/** [HabitWithSchedules] con el hábito tal como vale en [date] ([habitOn]). */
fun HabitWithSchedules.on(date: LocalDate): HabitWithSchedules =
    if (habit.pending == null) this else copy(habit = habitOn(habit, date))

/**
 * Pendiente desde [from] con los campos de [draft] que difieren de [base], o `null` si ninguno
 * cambia («Solo cambia lo preparado», D-031). Quitar la hora es `clearTime`.
 */
fun pendingChange(base: Habit, draft: HabitDraft, from: LocalDate): PendingHabitChange? = PendingHabitChange(
    from = from,
    title = normalizeTitle(draft.name).takeIf { it != base.title },
    area = draft.area.takeIf { it != base.area },
    type = draft.type.takeIf { it != base.type },
    minutes = draft.minutes.takeIf { it != base.minutes },
    startTime = draft.startTime?.takeIf { it != base.startTime },
    clearTime = draft.startTime == null && base.startTime != null,
).takeUnless { it.isEmpty }

/**
 * [habit] tras guardar la hoja normal en [date] (vale ya, D-031). Solo cambian los campos que la hoja
 * cambia respecto a lo que mostraba ([habitOn] de [date]); esos campos salen del pendiente: la
 * edición más reciente gana. Los demás conservan su valor y su pendiente. El archivo no cambia.
 */
fun habitAfterEdit(habit: Habit, draft: HabitDraft, date: LocalDate): Habit {
    val shown = habitOn(habit, date)
    val title = normalizeTitle(draft.name)
    val newTitle = title != shown.title
    val newArea = draft.area != shown.area
    val newType = draft.type != shown.type
    val newMinutes = draft.minutes != shown.minutes
    val newTime = draft.startTime != shown.startTime
    val pending = habit.pending?.let { p ->
        p.copy(
            title = p.title.takeUnless { newTitle },
            area = p.area.takeUnless { newArea },
            type = p.type.takeUnless { newType },
            minutes = p.minutes.takeUnless { newMinutes },
            startTime = p.startTime.takeUnless { newTime },
            clearTime = p.clearTime && !newTime,
        )
    }
    return habit.copy(
        title = if (newTitle) title else habit.title,
        area = if (newArea) draft.area else habit.area,
        type = if (newType) draft.type else habit.type,
        minutes = if (newMinutes) draft.minutes else habit.minutes,
        startTime = if (newTime) draft.startTime else habit.startTime,
        pending = pending?.takeUnless { it.isEmpty },
    )
}

/**
 * Si [a] y [b] valen lo mismo en [dates] (mismos valores resueltos, mismo pendiente aún futuro y
 * mismo archivo): guardar [a] en lugar de [b] no cambiaría nada.
 */
fun sameEffect(a: Habit, b: Habit, vararg dates: LocalDate): Boolean = dates.all { habitOn(a, it) == habitOn(b, it) }
