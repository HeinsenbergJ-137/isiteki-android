package com.isiteki.app.feature.today

import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.DaySetting
import com.isiteki.app.ui.components.EditorUi
import kotlinx.datetime.LocalDate

/** Fila de un hábito en una lista de un día (hoy o ayer). */
data class HabitRowUi(
    val id: String,
    val title: String,
    val type: HabitType,
    /** `Cuerpo · 45 min`, o `Cuerpo · 30 min hoy` si hoy tiene otros minutos (D-028). */
    val subtitle: String,
    val done: Boolean,
    /** Progreso semanal `1/2` o `2/2 ✓`; `null` en hábitos de días fijos. */
    val weekly: String? = null,
    /** Objetivo semanal ya cumplido: la fila se pinta como hecha. */
    val weeklyMet: Boolean = false,
    /** La semana exige menos que N (D-020): se añade `· semana parcial` en gris. */
    val partialWeek: Boolean = false,
    /** Hora efectiva `07:00` (solo en HOY); `null` sin hora. */
    val time: String? = null,
    /** Hoy tiene otra hora que la del hábito: se pinta en blanco. */
    val timeChanged: Boolean = false,
)

/** Hoja «Solo hoy» de un hábito de HOY (D-028): cada cambio se guarda al momento. */
data class SoloTodayUi(
    val habitId: String,
    /** `Solo hoy · Entrenar`. */
    val title: String,
    /** Ya registrado hoy: solo `Ya está hecho.` y `Editar hábito ›`. */
    val done: Boolean,
    val setting: DaySetting,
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
    /** `MAR 08 DIC`. */
    val header: String = "",
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val shieldAvailable: Boolean = true,
    /** `Un hábito basta para que hoy cuente.` si hoy aún no hay nada marcado. */
    val nudge: String? = null,
    /** `3/5`: programados de hoy cumplidos / programados. */
    val todayCount: String = "",
    /** Hábitos de hoy en orden de agenda (D-028), sin los quitados. */
    val habits: List<HabitRowUi> = emptyList(),
    val weekly: List<HabitRowUi> = emptyList(),
    /** Alguna fila de hoy tiene hora: se reserva la columna de la izquierda. */
    val timeColumn: Boolean = false,
    /** Quitados de hoy: fuera de la lista, en `Quitados de hoy (N) ›`. */
    val skipped: List<HabitRowUi> = emptyList(),
    val skippedOpen: Boolean = false,
    /** `PLANIFICA HOY · 30 s ›`: hoy tiene hábitos y aún no está planificado. */
    val planToday: Boolean = false,
    /** `Planifica mañana ›`: desde la hora de la noche, si mañana tiene hábitos sin plan. */
    val planTomorrow: Boolean = false,
    val tomorrowDate: LocalDate? = null,
    val solo: SoloTodayUi? = null,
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
    /** Barra del pie: progreso del nivel global (el texto del nivel está en Personaje). */
    val levelProgress: Float = 0f,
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
    /** Hábito con la hoja «Solo hoy» abierta. */
    val soloHabitId: String? = null,
    val skippedOpen: Boolean = false,
    val editor: EditorUi? = null,
    val micro: MicroCelebration? = null,
    val fullDay: Boolean = false,
    val notice: String? = null,
)
