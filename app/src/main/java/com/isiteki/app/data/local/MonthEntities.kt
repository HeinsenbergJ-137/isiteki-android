package com.isiteki.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.domain.model.LifeMark
import com.isiteki.app.domain.model.MonthGoal
import com.isiteki.app.domain.model.MonthPlan
import com.isiteki.app.domain.model.MonthReflection
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

// Tablas de la Fase 6 (v7, D-031). Las dos son **locales**, sin columnas de sync, como `future_self`:
// son privadas (D-023) y nunca se suben mientras no se decida otra cosa.

/** Plan de un mes: mantra y hasta 3 objetivos. Una fila por mes (`YYYY-MM`). */
@Entity(tableName = "month_plans")
data class MonthPlanEntity(
    @PrimaryKey val month: YearMonth,
    val mantra: String?,
    @ColumnInfo(name = "goal_1") val goal1: String?,
    @ColumnInfo(name = "goal_2") val goal2: String?,
    @ColumnInfo(name = "goal_3") val goal3: String?,
    @ColumnInfo(name = "goal_1_done") val goal1Done: Boolean,
    @ColumnInfo(name = "goal_2_done") val goal2Done: Boolean,
    @ColumnInfo(name = "goal_3_done") val goal3Done: Boolean,
    /** `LISTO` de «Prepara el mes», epoch ms; `null` si no se ha preparado. */
    @ColumnInfo(name = "prepared_at") val preparedAt: Long?,
    /** Reflexión del mes (v9, D-039): de 1 a 10 o `null`. Privada: nunca se sube. */
    @ColumnInfo(name = "reflection_focus") val reflectionFocus: Int? = null,
    @ColumnInfo(name = "reflection_energy") val reflectionEnergy: Int? = null,
    @ColumnInfo(name = "reflection_progress") val reflectionProgress: Int? = null,
    /** Hábito protagonista del mes (v9, D-039), sin clave foránea: lo resuelve `leadHabitOn`. */
    @ColumnInfo(name = "lead_habit_id") val leadHabitId: String? = null,
) {
    fun toDomain() = MonthPlan(
        month = month,
        mantra = mantra?.takeIf { it.isNotBlank() },
        goals = listOf(goal1 to goal1Done, goal2 to goal2Done, goal3 to goal3Done)
            .mapIndexedNotNull { slot, (text, done) -> text?.takeIf { it.isNotBlank() }?.let { MonthGoal(slot, it, done) } },
        preparedAtMillis = preparedAt,
        reflection = MonthReflection(reflectionFocus, reflectionEnergy, reflectionProgress).takeUnless { it.isEmpty },
        leadHabitId = leadHabitId,
    )

    companion object {
        /** Fila de [plan]: los objetivos van a su hueco ([MonthGoal.slot]). */
        fun of(plan: MonthPlan): MonthPlanEntity {
            val bySlot = plan.goals.associateBy { it.slot }
            return MonthPlanEntity(
                month = plan.month,
                mantra = plan.mantra,
                goal1 = bySlot[0]?.text,
                goal2 = bySlot[1]?.text,
                goal3 = bySlot[2]?.text,
                goal1Done = bySlot[0]?.done ?: false,
                goal2Done = bySlot[1]?.done ?: false,
                goal3Done = bySlot[2]?.done ?: false,
                preparedAt = plan.preparedAtMillis,
                reflectionFocus = plan.reflection?.focus,
                reflectionEnergy = plan.reflection?.energy,
                reflectionProgress = plan.reflection?.progress,
                leadHabitId = plan.leadHabitId,
            )
        }
    }
}

/**
 * «Lo mejor del día». Una fila por día. Borrarlo deja el texto vacío (nunca `DELETE`,
 * ARCHITECTURE.md §5.3): una fila vacía no se lee como nota.
 */
@Entity(tableName = "day_notes")
data class DayNoteEntity(
    @PrimaryKey @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "best_of_day") val bestOfDay: String,
) {
    fun toDomain() = DayNote(localDate, bestOfDay)
}

/**
 * Fecha marcada en VIDA (v9, D-039). Tabla **local**, sin sync, como `day_notes`. Borrarla deja la
 * etiqueta vacía (nunca `DELETE`, ARCHITECTURE.md §5.3): una fila vacía no se lee como marca.
 */
@Entity(tableName = "life_marks")
data class LifeMarkEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    val date: LocalDate,
    val label: String,
    /** Alta, epoch ms (solo orden y auditoría). */
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    fun toDomain() = LifeMark(id, date, label)
}
