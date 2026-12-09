package com.isiteki.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import kotlinx.datetime.LocalDate

/**
 * Hito alcanzado (v8, D-034). Tabla **local**, sin columnas de sync: los hitos salen de los registros
 * y se pueden recalcular. Id `tipo|valor|área` ([Milestone.id]): cada hito existe una sola vez.
 */
@Entity(tableName = "milestones")
data class MilestoneEntity(
    @PrimaryKey val id: String,
    val type: MilestoneType,
    val value: Int,
    val area: Area?,
    @ColumnInfo(name = "achieved_on") val achievedOn: LocalDate,
    val celebrated: Boolean,
) {
    fun toDomain() = Milestone(type, value, area, achievedOn, celebrated)

    companion object {
        fun of(milestone: Milestone) = MilestoneEntity(
            id = milestone.id,
            type = milestone.type,
            value = milestone.value,
            area = milestone.area,
            achievedOn = milestone.achievedOn,
            celebrated = milestone.celebrated,
        )
    }
}
