package com.isiteki.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Completion
import com.isiteki.app.domain.model.Difficulty
import com.isiteki.app.domain.model.Mission
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

@Entity(tableName = "missions")
data class MissionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val area: Area,
    val difficulty: Difficulty,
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

fun MissionEntity.toDomain() = Mission(
    id = id,
    title = title,
    area = area,
    difficulty = difficulty,
    daysOfWeek = daysOfWeek,
    time = time,
)

fun Mission.toEntity() = MissionEntity(
    id = id,
    title = title,
    area = area,
    difficulty = difficulty,
    daysOfWeek = daysOfWeek,
    time = time,
)

fun CompletionEntity.toDomain() = Completion(missionId = missionId, date = date, xp = xp)

fun Completion.toEntity() = CompletionEntity(missionId = missionId, date = date, xp = xp)
