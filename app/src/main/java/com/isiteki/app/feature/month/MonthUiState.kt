package com.isiteki.app.feature.month

import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.rules.MonthCell
import com.isiteki.app.ui.components.EditorUi
import com.isiteki.app.ui.components.SystemNoticeUi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** Pestañas `MES · VIDA`. */
enum class MonthTab { MONTH, LIFE }

/**
 * Columna de la cuadrícula: nombre en vertical y `2/sem` debajo si es semanal. [lead]: es el hábito
 * protagonista del mes (D-039): su cabecera brilla.
 */
data class MonthColumnUi(val id: String, val title: String, val weekly: String?, val lead: Boolean = false)

/** Hábito que se puede elegir protagonista en Mes (D-039). */
data class LeadChoiceUi(val id: String, val title: String)

/** Grupo de columnas (`CUMPLIR SIEMPRE`, `ME GUSTARÍA`, `EVITAR`). */
data class MonthGroupUi(val label: String, val columns: List<MonthColumnUi>)

/** Fila de un día: `9 X` y una celda por columna, en el orden de los grupos. */
data class MonthDayUi(
    val date: LocalDate,
    val number: String,
    val letter: String,
    val isToday: Boolean,
    /** Domingo: línea de semana debajo. */
    val endsWeek: Boolean,
    val cells: List<MonthCell>,
)

/** Objetivo del mes con su cuadrado. */
data class MonthGoalUi(val slot: Int, val number: String, val text: String, val done: Boolean)

/** Línea de «Lo mejor del día». [editable]: hoy, o ayer mientras siga abierto. */
data class BestOfDayUi(val date: LocalDate, val label: String, val text: String, val editable: Boolean)

/** Hábito en la hoja del día. [markable]: la ventana de registro está abierta (`checkLog`). */
data class DayHabitUi(val id: String, val title: String, val done: Boolean, val markable: Boolean)

/** Hoja del día (al tocar una fila de la cuadrícula). */
data class DaySheetUi(
    val date: LocalDate,
    val title: String,
    /** `3/4`. */
    val tally: String,
    val sleep: String,
    val bestOfDay: String?,
    val habits: List<DayHabitUi>,
)

/** Hoja del hábito (al tocar el nombre de una columna). */
data class HabitSheetUi(
    val id: String,
    val title: String,
    /** `% ESTE MES`, o `SEMANAL` si fue semanal todo el mes. */
    val percentLabel: String = "% ESTE MES",
    /** `80 %` o `--`; si fue semanal todo el mes, `6 veces este mes`. */
    val percent: String,
    val times: String,
    val minutes: String,
    /** Activo hoy: se puede editar y archivar. */
    val canEdit: Boolean,
    val confirmArchive: Boolean = false,
)

/** Fila de «Hábitos del mes». [upcoming]: `desde el 1 ENE` si tiene un cambio que aún no vale. */
data class MonthHabitUi(
    val id: String,
    val title: String,
    val detail: String,
    val type: HabitType,
    val upcoming: String?,
)

/** Fecha marcada en la línea de VIDA: `[12/03/2027 · Cumpleaños de mamá]`; tocarla la edita (D-039). */
data class LifeMarkUi(val id: String, val line: String)

/** Hoja para crear o editar una fecha marcada ([id] `null`: nueva). */
data class LifeMarkEditorUi(
    val id: String?,
    val date: LocalDate,
    /** `12/03/2027`. */
    val dateText: String,
    val label: String,
    /** Fechas que admite el selector: del nacimiento al final del horizonte (`lifeHorizonEnd`). */
    val minDate: LocalDate,
    val maxDate: LocalDate,
    val pickingDate: Boolean = false,
    /** Lo que falta para guardar (`validateLifeMark`), o `null`. */
    val error: String? = null,
    val canSave: Boolean = false,
    val confirmDelete: Boolean = false,
    /** Guardando: el borrador sigue abierto hasta que Room responde (Codex 8.2, hallazgo 7). */
    val saving: Boolean = false,
)

/** VIDA: [summary] y [line] solo con fecha de nacimiento ([hasBirth]). */
data class LifeUi(
    val hasBirth: Boolean = false,
    val total: Int = 0,
    val lived: Int = 0,
    /** Índice (0) de la semana actual en la cuadrícula; `null` si pasa del horizonte. */
    val current: Int? = null,
    /** `SEMANA 1.407 DE 4.160 · 33,8 %`. */
    val summary: String = "",
    /** `Esta semana no vuelve.` (modo duro) o `Te quedan 2.753 semanas.`. */
    val line: String = "",
    /** Índices (0) de las semanas con alguna fecha marcada: contorno blanco de 1 dp (D-039). */
    val marked: Set<Int> = emptySet(),
    /** Semana tocada (índice 0), o `null`. */
    val selected: Int? = null,
    /** `SEMANA 1.651 · 08/03/2027`: la semana tocada y su primer día. */
    val selectedTitle: String = "",
    val selectedMarks: List<LifeMarkUi> = emptyList(),
    /** Quedan huecos (menos de 100 marcas): `MARCAR FECHA` activo. */
    val canMark: Boolean = true,
    val editor: LifeMarkEditorUi? = null,
    /**
     * Marcas que quedaron fuera de la cuadrícula (se acortó el horizonte o cambió el nacimiento): se
     * listan aparte para moverlas o borrarlas, y siguen contando para el tope (Codex 8.2, hallazgo 5).
     */
    val outsideMarks: List<LifeMarkUi> = emptyList(),
)

data class MonthUiState(
    val loading: Boolean = true,
    val tab: MonthTab = MonthTab.MONTH,
    val month: YearMonth? = null,
    /** `DICIEMBRE 2026`. */
    val title: String = "",
    val canGoNext: Boolean = false,
    /** Mes que se ofrece preparar y su línea `PREPARA ENERO ›`. */
    val prepare: YearMonth? = null,
    val prepareLabel: String? = null,
    val mantra: String? = null,
    val mantraEditable: Boolean = false,
    /** `[FOCO 7 · ENERGÍA 5 · AVANCE 8]` bajo el mantra si el mes tiene reflexión (D-039). */
    val reflection: String? = null,
    /** Nombre del protagonista del mes (D-039), o `null`. */
    val lead: LeadChoiceUi? = null,
    /** El protagonista se elige o se quita aquí: solo el mes en curso, como el mantra. */
    val leadEditable: Boolean = false,
    /** Lista para elegir protagonista; no vacía solo con [leadPicker] abierto. */
    val leadChoices: List<LeadChoiceUi> = emptyList(),
    val leadPicker: Boolean = false,
    val goals: List<MonthGoalUi> = emptyList(),
    val goalsEditable: Boolean = false,
    val groups: List<MonthGroupUi> = emptyList(),
    val days: List<MonthDayUi> = emptyList(),
    /** Horas de sueño por día (la noche de D a D+1 en D+1, D-008). */
    val sleep: List<Float?> = emptyList(),
    val bestOfDay: List<BestOfDayUi> = emptyList(),
    val daySheet: DaySheetUi? = null,
    val habitSheet: HabitSheetUi? = null,
    val habits: List<MonthHabitUi> = emptyList(),
    val archived: List<MonthHabitUi> = emptyList(),
    /** Sube si no se pudo guardar un orden nuevo: la lista vuelve al último orden guardado. */
    val reorderFailures: Int = 0,
    val editor: EditorUi? = null,
    val notice: SystemNoticeUi? = null,
    val life: LifeUi = LifeUi(),
) {
    val todayIndex: Int? get() = days.indexOfFirst { it.isToday }.takeIf { it >= 0 }
}

/** Estado efímero de la pantalla, fuera de los datos. */
internal data class MonthTransient(
    /** Mes mostrado; `null` = el mes en curso. */
    val shown: YearMonth? = null,
    val tab: MonthTab = MonthTab.MONTH,
    val selectedDay: LocalDate? = null,
    val selectedHabit: String? = null,
    val confirmArchive: Boolean = false,
    val editor: EditorUi? = null,
    val notice: SystemNoticeUi? = null,
    val reorderFailures: Int = 0,
    val leadPicker: Boolean = false,
    /** Semana tocada en VIDA (índice 0). */
    val lifeWeek: Int? = null,
    val markDraft: MarkDraft? = null,
)

/** Fecha marcada que se está creando ([id] `null`) o editando. */
internal data class MarkDraft(
    val id: String?,
    val date: LocalDate,
    val label: String,
    val pickingDate: Boolean = false,
    val confirmDelete: Boolean = false,
    val saving: Boolean = false,
    /** Por qué no se guardó la última vez (p. ej., otra marca ocupó la plaza 100). */
    val writeError: String? = null,
)
