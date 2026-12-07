package com.isiteki.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.isiteki.app.domain.model.Area
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

@Entity(tableName = "missions")
data class MissionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val area: Area,
    val difficulty: String, // Esquema v1 heredado: se sustituye en el Hito 2.
    val daysOfWeek: Set<DayOfWeek>,
    val time: LocalTime?,
)

/** Una misión completada en una fecha. Como mucho una por misión y día. */
@Entity(
    tableName = "completions",
    foreignKeys = [
        ForeignKey(
            entity = MissionEntity::class,
            parentColumns = ["id"],
            childColumns = ["missionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["missionId", "date"], unique = true), Index("date")],
)
data class CompletionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val missionId: Long,
    val date: LocalDate,
    val xp: Int,
)
