package com.isiteki.app.domain.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth

/** Áreas de vida: son los 4 atributos del personaje (D-015). */
enum class Area(val displayName: String) {
    MIND("Mente"),
    BODY("Cuerpo"),
    CAREER("Profesión"),
    FAMILY("Familia"),
}

/**
 * Tipo de hábito. Decide la forma con la que se dibuja en la UI
 * (relleno = no negociable, contorno = aspiracional, X = a evitar).
 */
enum class HabitType(val displayName: String) {
    NON_NEGOTIABLE("Cumplir siempre"),
    ASPIRATIONAL("Me gustaría"),

    /** Hábito negativo: se registra cuando se confirma que se evitó, y suma sus minutos igual. */
    AVOID("Evitar"),
}

/**
 * Hábito (en la UI también "misión").
 *
 * Cuándo toca lo dicen sus [HabitSchedule] versionados, no el propio hábito: así editar los días
 * no reescribe la historia (D-002).
 *
 * @param minutes lo que suma al cumplirlo (5 a 240). Se congela en cada registro: cambiarlo solo
 * cuenta desde ese día (D-015).
 * @param createdOn día local de alta: antes no está programado.
 * @param archivedOn día local de baja: desde ese día (incluido) deja de estar programado.
 * Los días anteriores conservan su historia y sus horas.
 * @param startTime hora por defecto del hábito, o `null` si no tiene (D-028). No está versionada: no
 * cambia horas ni semana, así que cambiarla vale desde ya. Un [DayPlan] puede cambiarla para un día.
 * @param pending cambio preparado en «Prepara el mes» con fecha efectiva (D-031). No se aplica
 * reescribiendo la fila: los valores de cada fecha los resuelve `habitOn` (los de arriba antes de
 * [PendingHabitChange.from], con el pendiente encima desde ese día).
 */
data class Habit(
    val id: String,
    val title: String,
    val area: Area,
    val type: HabitType,
    val minutes: Int,
    val createdOn: LocalDate,
    val archivedOn: LocalDate? = null,
    val sortOrder: Int = 0,
    val templateKey: String? = null,
    val startTime: LocalTime? = null,
    val pending: PendingHabitChange? = null,
    /** Su aviso suena como alarma (D-042): fuerte, en bucle y a pantalla completa. No versionado. */
    val alarm: Boolean = false,
)

/**
 * Cambio de un hábito preparado en «Prepara el mes» (D-031): **solo los campos que se cambiaron**
 * al prepararlo (`null` = sin cambio). Vale desde [from] (el día 1, o el primer día editable si se
 * prepara el mes en curso con hoy ya cerrado). Antes de [from] mandan los valores del hábito. Una
 * edición normal posterior de un mismo campo gana: borra ese campo de aquí.
 *
 * @param clearTime desde [from] el hábito va sin hora («quitar la hora»). Distingue «sin cambio»
 * (`startTime = null`, `clearTime = false`) de «quitar la hora». Manda sobre [startTime].
 */
data class PendingHabitChange(
    val from: LocalDate,
    val title: String? = null,
    val area: Area? = null,
    val type: HabitType? = null,
    val minutes: Int? = null,
    val startTime: LocalTime? = null,
    val clearTime: Boolean = false,
) {
    /** Si no cambia ningún campo. */
    val isEmpty: Boolean
        get() = title == null && area == null && type == null && minutes == null && startTime == null && !clearTime
}

/**
 * Plan de un hábito para un día concreto (D-028): lo que cambia «solo ese día» sin tocar el hábito.
 * Como mucho uno por hábito y día. Las reglas que lo interpretan están en `PlanRules.kt`.
 *
 * @param startTime hora solo para ese día; `null` = la del hábito.
 * @param clearTime ese día va sin hora aunque el hábito tenga una por defecto. Manda sobre [startTime].
 * @param minutes minutos solo para ese día; `null` = los del hábito. Los congela el registro de ese día.
 * @param skipped «quitado de hoy»: sale de la lista de Hoy y no suena, pero **sigue exigido** (la
 * semana y la racha no cambian). Registrarlo después lo devuelve a `false`.
 */
data class DayPlan(
    val habitId: String,
    val localDate: LocalDate,
    val startTime: LocalTime? = null,
    val clearTime: Boolean = false,
    val minutes: Int? = null,
    val skipped: Boolean = false,
)

/** Cuándo toca un hábito. */
sealed interface Cadence {
    /** Días fijos de la semana ("L M X J V S D"). */
    data class Days(val days: Set<DayOfWeek>) : Cadence

    /** N veces por semana (lunes a domingo), cualquier día. No está programado ningún día concreto. */
    data class TimesPerWeek(val times: Int) : Cadence
}

/**
 * Versión de la programación de un hábito: desde [effectiveFrom] (incluido) se aplica [cadence]
 * hasta que empiece la siguiente versión. Como mucho una versión por hábito y fecha efectiva.
 */
data class HabitSchedule(
    val habitId: String,
    val effectiveFrom: LocalDate,
    val cadence: Cadence,
)

/**
 * Registro de un hábito cumplido (o evitado) en un día local. Como mucho uno por hábito y día.
 * Los minutos y el área se congelan al registrar: editar el hábito después no cambia el pasado.
 *
 * @param createdAtMillis cuándo se creó el registro (epoch ms UTC, `created_at`), solo auditoría:
 * nunca decide el día (D-001). Sirve para saber si se marcó tarde ([com.isiteki.app.domain.rules.isLateLog]).
 */
data class HabitLog(
    val habitId: String,
    val localDate: LocalDate,
    val minutes: Int,
    val areaAtLog: Area,
    val createdAtMillis: Long? = null,
)

/**
 * Revisión matutina confirmada de [reviewedDate] (el día anterior al de la revisión).
 * No suma tiempo. Al confirmarse, [reviewedDate] queda cerrado. «Lo mejor del día» ya no vive aquí
 * sino en [DayNote] (D-031).
 *
 * @param sleepHours horas dormidas la noche que siguió a [reviewedDate] (la que acaba
 * la mañana de la revisión). En el mes se dibujan en el día en que uno se despierta.
 * @param mood ánimo de la mañana de la revisión (`¿Cómo estás hoy?`, 1 a 5; D-035), es decir, del día
 * siguiente a [reviewedDate]. `null` en las revisiones anteriores a la v8. **Privado**, como el sueño:
 * solo lo ve su dueño y la sincronización (Fase 9) no lo subirá nunca.
 */
data class MorningReview(
    val reviewedDate: LocalDate,
    val sleepHours: Float?,
    val mood: Int? = null,
)

/**
 * «Lo mejor del día» de [date] (D-031): 1 línea, como mucho 80 grafemas. Privado y local (D-023):
 * nunca se sube. Se escribe en Mes (hoy y ayer abierto) o en la revisión de la mañana.
 */
data class DayNote(
    val date: LocalDate,
    val bestOfDay: String,
)

/**
 * Plan de un mes (D-031): mantra y hasta 3 objetivos. Privado y local, como [FutureSelf]. Los
 * objetivos son solo texto: no dan horas ni tocan la racha ni la semana.
 *
 * @param preparedAtMillis cuándo se pulsó `LISTO` en «Prepara el mes» (epoch ms, solo auditoría);
 * `null` si el mes no se ha preparado (el mantra se puede escribir sin prepararlo).
 * @param reflection reflexión de este mes, escrita al cerrarlo (D-039); `null` si no tiene.
 * @param leadHabitId hábito protagonista del mes (D-039), o `null`. Lo que se pinta cada día lo
 * resuelve `leadHabitOn`: un hábito archivado o fuera del mes deja el protagonista vacío esos días.
 */
data class MonthPlan(
    val month: YearMonth,
    val mantra: String? = null,
    val goals: List<MonthGoal> = emptyList(),
    val preparedAtMillis: Long? = null,
    val reflection: MonthReflection? = null,
    val leadHabitId: String? = null,
)

/**
 * Reflexión del mes (idea 12, D-039): Foco, Energía y Avance de 1 a 10, cada uno opcional. Privada
 * y local, como el ánimo: nunca se sube. No da horas ni toca racha, semana ni hitos.
 */
data class MonthReflection(
    val focus: Int? = null,
    val energy: Int? = null,
    val progress: Int? = null,
) {
    /** Sin ningún valor. */
    val isEmpty: Boolean get() = focus == null && energy == null && progress == null
}

/**
 * Fecha marcada en VIDA (idea 15, D-039): un día de la vida con su etiqueta (1 a 30 grafemas).
 * Tabla local `life_marks`, sin sync: nunca se sube. No tiene avisos.
 */
data class LifeMark(
    val id: String,
    val date: LocalDate,
    val label: String,
)

/** Objetivo [slot] (0 a 2) de un mes. */
data class MonthGoal(
    val slot: Int,
    val text: String,
    val done: Boolean = false,
)

/**
 * @param birthDate fecha de nacimiento, para el reloj de vida en semanas. Opcional: sin ella, Hoy
 * muestra solo la fecha.
 * @param lifeHorizonYears horizonte de referencia del reloj de vida (50 a 100, 80 por defecto).
 */
data class Profile(
    val id: String,
    val name: String,
    val startDate: LocalDate,
    val reviewTime: LocalTime,
    val birthDate: LocalDate?,
    val lifeHorizonYears: Int = DEFAULT_LIFE_HORIZON_YEARS,
)

const val DEFAULT_LIFE_HORIZON_YEARS = 80

/** Hábito con todas sus versiones de programación. */
data class HabitWithSchedules(
    val habit: Habit,
    val schedules: List<HabitSchedule>,
)

/**
 * Frase del yo futuro de un área («cómo quieres ser dentro de 5 años») y su meta en horas.
 * Privada: solo la ve su dueño y nunca se sube (D-023, punto 6). [phrase] puede estar vacía.
 */
data class FutureSelf(
    val area: Area,
    val phrase: String,
    val goalHours: Int = DEFAULT_GOAL_HOURS,
)

const val DEFAULT_GOAL_HOURS = 500

/** Tipo de hito de la celebración grande (D-034). */
enum class MilestoneType {
    /** Subir de nivel global: [Milestone.value] = nivel alcanzado. */
    GLOBAL_LEVEL,

    /** Subir de nivel en un área: [Milestone.value] = nivel alcanzado. */
    AREA_LEVEL,

    /** Racha de 7, 30, 66, 100 y cada 100 días: [Milestone.value] = días. */
    STREAK,

    /** DOMINIO de un área (1.000 h): [Milestone.value] = 1000. */
    MASTERY,
}

/**
 * Hito alcanzado (D-034). Se celebra **una sola vez en la vida**: desmarcar y volver a marcar no lo
 * repite. Tabla local `milestones`, sin sync: se puede recalcular con `domain/rules`.
 *
 * @param area el área de [MilestoneType.AREA_LEVEL] y [MilestoneType.MASTERY]; `null` en los demás.
 * @param achievedOn primer día local en que se alcanzó (con los registros de ese momento).
 * @param celebrated ya se mostró, o se guardó al sembrar lo que ya estaba alcanzado (nunca se muestra).
 */
data class Milestone(
    val type: MilestoneType,
    val value: Int,
    val area: Area?,
    val achievedOn: LocalDate,
    val celebrated: Boolean = false,
) {
    /** `tipo|valor|área` (sin `|área` si no tiene): `STREAK|30`, `AREA_LEVEL|5|BODY`. Estable. */
    val id: String get() = milestoneId(type, value, area)
}

/** Id estable de un hito: `tipo|valor|área`, sin la última parte si no tiene área. */
fun milestoneId(type: MilestoneType, value: Int, area: Area?): String =
    listOfNotNull(type.name, value.toString(), area?.name).joinToString("|")
