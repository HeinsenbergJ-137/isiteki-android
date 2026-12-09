package com.isiteki.app.feature.today

import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.ui.components.EditorUi
import kotlinx.datetime.LocalDate

/** Fila de un hábito en una lista de un día (hoy o ayer). */
data class HabitRowUi(
    val id: String,
    val title: String,
    val type: HabitType,
    /** `Cuerpo · 45 min`. */
    val subtitle: String,
    val done: Boolean,
    /** Progreso semanal `1/2` o `2/2 ✓`; `null` en hábitos de días fijos. */
    val weekly: String? = null,
    /** Objetivo semanal ya cumplido: la fila se pinta como hecha. */
    val weeklyMet: Boolean = false,
    /** La semana exige menos que N (D-020): se añade `· semana parcial` en gris. */
    val partialWeek: Boolean = false,
)

/** Celebración micro al marcar (Fase 3, §3.5). [id] distingue dos celebraciones seguidas de la misma fila. */
data class MicroCelebration(
    val id: Long,
    val habitId: String,
    /** `+45 min`. */
    val badge: String,
    /** `+45 min a Cuerpo. Esto se queda.`, o `… Tarde, pero cuenta.` si se marcó ayer. */
    val message: String,
    /** Marcado tarde (pestaña AYER): sin vibración y nunca «DÍA QUE CUENTA». */
    val late: Boolean = false,
    /** Día de la fila celebrada: la misma fila de la otra pestaña no la muestra. */
    val date: LocalDate? = null,
    /** La vibración aún no se ha hecho: se consume una sola vez por celebración. */
    val haptic: Boolean = !late,
)

data class TodayUiState(
    val loading: Boolean = true,
    val date: LocalDate? = null,
    /** `MAR 08 DIC · SEMANA 1.534 DE 4.160`. */
    val header: String = "",
    /** `Esta semana no vuelve.` en modo duro. */
    val hardModeLine: String? = null,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val shieldAvailable: Boolean = true,
    /** `Un hábito basta para que hoy cuente.` si hoy aún no hay nada marcado. */
    val nudge: String? = null,
    /** `3/5`: programados de hoy cumplidos / programados. */
    val todayCount: String = "",
    val habits: List<HabitRowUi> = emptyList(),
    val weekly: List<HabitRowUi> = emptyList(),
    val yesterdayDate: LocalDate? = null,
    /** `AYER · LUN 07 DIC  2/4` (sin cuenta si ayer no había días fijos). */
    val yesterdayTitle: String = "",
    /** Punto en la pestaña (`AYER ·`): ayer sigue abierto y tiene hábitos programados sin marcar. */
    val yesterdayDot: Boolean = false,
    val yesterdayHabits: List<HabitRowUi> = emptyList(),
    /** Semanales activos ayer, con lo marcado ayer y el progreso de la semana de ayer. */
    val yesterdayWeekly: List<HabitRowUi> = emptyList(),
    /** Ayer se puede marcar: sigue abierto (D-016). Si no, la pestaña es de solo lectura. */
    val yesterdayEditable: Boolean = false,
    /** `Ayer ya está cerrado.` cuando su revisión ya se confirmó. */
    val yesterdayClosedLine: String? = null,
    /** La revisión de la mañana (sueño y momento) de ayer se puede hacer. */
    val reviewAvailable: Boolean = false,
    /** `HOY +1 h 25 min`. */
    val minutesToday: String = "HOY +0 min",
    /** `Nivel 7 · te faltan 6 h para el 8`. */
    val levelText: String = "",
    val levelProgress: Float = 0f,
    val showEditHint: Boolean = false,
    val streakHelpOpen: Boolean = false,
    val editor: EditorUi? = null,
    val micro: MicroCelebration? = null,
    /** Celebración «DÍA QUE CUENTA» pendiente de mostrar (una vez por día). */
    val fullDay: Boolean = false,
    /** Aviso puntual (toque rechazado). */
    val notice: String? = null,
)

/** Estado efímero de la pantalla (hojas abiertas, celebraciones, avisos). */
internal data class Transient(
    val streakHelpOpen: Boolean = false,
    val editor: EditorUi? = null,
    val micro: MicroCelebration? = null,
    val fullDay: Boolean = false,
    val notice: String? = null,
)
