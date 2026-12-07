package com.isiteki.app.domain.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Áreas de vida: son los 4 atributos del personaje. */
enum class Area(val displayName: String) {
    TIME("Tiempo"),
    HEALTH("Salud"),
    STUDY_WORK("Estudio y trabajo"),
    HOBBIES("Hobbies"),
}

/**
 * Tipo de hábito. Decide la XP y la forma con la que se dibuja en la UI
 * (relleno = no negociable, contorno = aspiracional, X = a evitar).
 */
enum class HabitType(val displayName: String) {
    NON_NEGOTIABLE("No negociable"),
    ASPIRATIONAL("Aspiracional"),

    /** Hábito negativo: se registra cuando se confirma que se evitó. */
    AVOID("A evitar"),
}

/**
 * Hábito (en la UI también "misión").
 *
 * Qué días está programado lo dicen sus [HabitSchedule] versionados, no el propio hábito:
 * así editar los días no reescribe la historia (D-002).
 *
 * @param createdOn día local de alta: antes no está programado.
 * @param archivedOn día local de baja: desde ese día (incluido) deja de estar programado.
 * Los días anteriores conservan su historia y su XP.
 */
data class Habit(
    val id: String,
    val title: String,
    val area: Area,
    val type: HabitType,
    val createdOn: LocalDate,
    val archivedOn: LocalDate? = null,
    val sortOrder: Int = 0,
    val templateKey: String? = null,
)

/**
 * Versión de la programación de un hábito: desde [effectiveFrom] (incluido) se aplica
 * [daysOfWeek] hasta que empiece la siguiente versión. Solo puede haber una versión por
 * hábito y fecha efectiva.
 */
data class HabitSchedule(
    val habitId: String,
    val effectiveFrom: LocalDate,
    val daysOfWeek: Set<DayOfWeek>,
)

/**
 * Registro de un hábito cumplido (o evitado) en un día local. Como mucho uno por hábito y día.
 * La XP y el área se congelan al registrar: editar el hábito después no cambia el pasado.
 */
data class HabitLog(
    val habitId: String,
    val localDate: LocalDate,
    val xpAwarded: Int,
    val areaAtLog: Area,
)

/**
 * Revisión matutina confirmada de [reviewedDate] (el día anterior al de la revisión).
 * No da XP (D-005). Al confirmarse, [reviewedDate] queda cerrado.
 *
 * @param sleepHours horas dormidas la noche que siguió a [reviewedDate] (la que acaba
 * la mañana de la revisión). En el mes se dibujan en el día en que uno se despierta.
 * @param memorableMoment momento memorable de [reviewedDate], 1 línea.
 */
data class MorningReview(
    val reviewedDate: LocalDate,
    val sleepHours: Float?,
    val memorableMoment: String?,
)

data class Profile(
    val id: String,
    val name: String,
    val startDate: LocalDate,
    val reviewTime: LocalTime,
)

/** Hábito con todas sus versiones de programación. */
data class HabitWithSchedules(
    val habit: Habit,
    val schedules: List<HabitSchedule>,
)
