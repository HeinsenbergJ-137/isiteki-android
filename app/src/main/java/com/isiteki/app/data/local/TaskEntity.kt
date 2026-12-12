package com.isiteki.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.isiteki.app.domain.model.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Tarea suelta (v10, D-041). Id UUIDv4: no tiene clave natural. Preparada para sync como `habits`
 * (columnas de [SyncColumns] y tombstone): la Fase de Cuentas la subirá para que un asistente pueda
 * leerla y escribirla. Sin CASCADE.
 */
@Entity(
    tableName = "tasks",
    foreignKeys = [ForeignKey(entity = ProfileEntity::class, parentColumns = ["id"], childColumns = ["profile_id"])],
    indices = [Index("profile_id"), Index("sync_status")],
)
data class TaskEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    val title: String,
    @ColumnInfo(name = "created_on") val createdOn: LocalDate,
    /** Día en que toca; `null` = inbox. */
    @ColumnInfo(name = "due_date") val dueDate: LocalDate?,
    /** Hora del aviso `HH:mm`; solo con [dueDate]. */
    @ColumnInfo(name = "due_time") val dueTime: LocalTime?,
    /** Día en que se completó; `null` = abierta. */
    @ColumnInfo(name = "completed_on") val completedOn: LocalDate?,
    /** Instante en que se completó, epoch ms; va siempre junto a [completedOn]. Solo auditoría y sync. */
    @ColumnInfo(name = "completed_at") val completedAt: Long?,
    /** Su aviso suena como alarma (v11, D-042); solo con [dueTime]. */
    @ColumnInfo(defaultValue = "0") val alarm: Boolean = false,
    @Embedded val sync: SyncColumns,
) {
    fun toDomain() = Task(
        id = id,
        title = title,
        createdOn = createdOn,
        dueDate = dueDate,
        dueTime = dueTime,
        completedOn = completedOn,
        createdAtMillis = sync.createdAt,
        alarm = alarm,
    )
}
