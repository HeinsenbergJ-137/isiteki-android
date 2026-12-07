package com.isiteki.app.domain.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Áreas de vida en las que el personaje sube de nivel. */
enum class Area(val displayName: String) {
    TIME("Tiempo"),
    HEALTH("Salud"),
    STUDY_WORK("Estudio y trabajo"),
    HOBBIES("Hobbies"),
}

enum class Difficulty {
    EASY,
    MEDIUM,
    HARD,
}

/**
 * Misión (hábito) programada.
 *
 * @param daysOfWeek días en los que está programada.
 * @param time hora prevista; `null` si no tiene hora concreta.
 */
data class Mission(
    val id: Long,
    val title: String,
    val area: Area,
    val difficulty: Difficulty,
    val daysOfWeek: Set<DayOfWeek>,
    val time: LocalTime?,
)

/** Registro de una misión completada en una fecha, con la XP que otorgó. */
data class Completion(
    val missionId: Long,
    val date: LocalDate,
    val xp: Int,
)

data class Profile(
    val name: String,
    val startDate: LocalDate,
)
