package com.isiteki.app.feature.month

import com.isiteki.app.domain.rules.DayHeatKind
import com.isiteki.app.domain.rules.MonthCell
import com.isiteki.app.domain.rules.StripCell
import com.isiteki.app.domain.rules.WeekState
import kotlinx.datetime.LocalDate

// Estado de SEMANA, MES y HÁBITOS (Mes de un vistazo, D-040).

/** Una cifra del resumen simple: `64 %` sobre `SEMANA`. */
data class SummaryCellUi(val value: String, val label: String)

/** Una casilla del calendario de calor (o de la fila de 7 días de SEMANA). */
data class HeatDayUi(
    val date: LocalDate,
    val number: String,
    val kind: DayHeatKind,
    /** Parte rellena de 0 a 1 en un día a medias. */
    val fraction: Float,
    val isToday: Boolean,
    /** Tiene «Lo mejor del día»: punto cuadrado arriba a la derecha. */
    val hasNote: Boolean,
    /** `10 de diciembre, 3 de 5` para el lector de pantalla. */
    val description: String,
)

/** `S1` … `S5`: contada en blanco, no contada con borde, la actual con su % y la raya del 70 %. */
data class WeekStripUi(val label: String, val state: WeekState, val percent: Int?)

/** Barra de un área: `Profesión  4 h 30 min`. [fraction] es su parte frente a la mayor. */
data class AreaBarUi(val area: String, val text: String, val fraction: Float)

/** HORAS: `+7 h 15 min`, una barra por área y la línea del área más cercana a subir. */
data class HoursUi(val total: String = "", val bars: List<AreaBarUi> = emptyList(), val closest: String? = null)

/** SUEÑO: una barra por noche (horas o `null`), la media y, en MES, la frase de sueño y cumplimiento. */
data class SleepUi(val nights: List<Float?> = emptyList(), val average: String? = null, val insight: String? = null) {
    val isEmpty: Boolean get() = nights.all { it == null }
}

/** Línea de «Lo mejor»: `JUE 10   Terminé la API`. */
data class NoteLineUi(val date: LocalDate, val label: String, val text: String)

/** FRENTE A NOVIEMBRE: % de días fijos con la diferencia y las horas al mismo día del mes. */
data class ComparisonUi(val title: String, val percent: String, val hours: String)

/** Pestaña MES de arriba abajo (D-040). */
data class MonthOverviewUi(
    val summary: List<SummaryCellUi> = emptyList(),
    /** Línea del sistema; solo en el mes en curso. */
    val nextStep: String? = null,
    /** Huecos antes del día 1 (el calendario empieza en lunes). */
    val leadingBlanks: Int = 0,
    val heat: List<HeatDayUi> = emptyList(),
    val weeks: List<WeekStripUi> = emptyList(),
    val hours: HoursUi = HoursUi(),
    val sleep: SleepUi = SleepUi(),
    /** Las 3 notas más recientes; [allNotes] para `VER TODAS ›`. */
    val notes: List<NoteLineUi> = emptyList(),
    val allNotes: List<NoteLineUi> = emptyList(),
    val comparison: ComparisonUi? = null,
)

/** Fila de COMPROMISOS DE LA SEMANA: 7 casillas y `3/6` (o `1/2 · semana parcial`). */
data class CommitmentUi(
    val id: String,
    val title: String,
    val cells: List<MonthCell>,
    val counter: String,
    val missing: Boolean,
    val lead: Boolean,
)

/** Pestaña SEMANA de arriba abajo (D-040). */
data class WeekUi(
    val monday: LocalDate? = null,
    /** `SEMANA 7–13 DIC`. */
    val title: String = "",
    val canGoPrevious: Boolean = false,
    val canGoNext: Boolean = false,
    val summary: List<SummaryCellUi> = emptyList(),
    val nextStep: String? = null,
    /** % de la semana de 0 a 1 para la barra con la raya del 70 %; `null` sin nada esperado. */
    val progress: Float? = null,
    val days: List<HeatDayUi> = emptyList(),
    /** Índice de hoy en [days], o `null` si la semana no es la actual. */
    val todayIndex: Int? = null,
    val commitments: List<CommitmentUi> = emptyList(),
    val hours: HoursUi = HoursUi(),
    val sleep: SleepUi = SleepUi(),
    val notes: List<NoteLineUi> = emptyList(),
)

/** Tarjeta de HÁBITOS: nombre completo, `3 de 4`, la línea mono y la tira del mes. */
data class HabitCardUi(
    val id: String,
    val title: String,
    val counter: String,
    val detail: String,
    val strip: List<StripCell>,
    /** Índice de hoy en [strip], con borde blanco; `null` en otro mes. */
    val todayIndex: Int?,
    val lead: Boolean,
    /** `desde el 1 ENE` si tiene un cambio que aún no vale. */
    val upcoming: String?,
)

/** `CUMPLIR SIEMPRE · 2` con sus tarjetas en el orden del usuario. */
data class HabitCardGroupUi(val label: String, val cards: List<HabitCardUi>)
