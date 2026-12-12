package com.isiteki.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.isiteki.app.domain.model.Area
import com.isiteki.app.domain.model.Cadence
import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.model.Habit
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.model.HabitSchedule
import com.isiteki.app.domain.model.HabitType
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.model.MorningReview
import com.isiteki.app.domain.model.PendingHabitChange
import com.isiteki.app.domain.model.Profile
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

// Esquema v3 (tiempo invertido, D-015), preparado para la sincronización offline-first (D-001).
// Todas las tablas: id TEXT (UUID en cliente), fechas de día como TEXT YYYY-MM-DD y las
// columnas comunes de SyncColumns. Nunca se hace DELETE físico: se usa is_deleted.

enum class SyncStatus {
    /** Cambio local aún no subido. Toda escritura local deja la fila así. */
    PENDING,
    SYNCED,
}

/**
 * Columnas comunes de sincronización.
 *
 * @property createdAt / [updatedAt] epoch ms UTC: solo auditoría y orden, nunca para decidir el día.
 * @property serverRevision revisión asignada por el servidor; `null` hasta la primera subida.
 */
data class SyncColumns(
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "server_revision") val serverRevision: Long? = null,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING,
    @ColumnInfo(name = "is_deleted") val isDeleted: Boolean = false,
) {
    /** Marca un cambio local: nueva `updated_at`, pendiente de subir. Conserva creación y revisión. */
    fun touched(now: Long, deleted: Boolean = isDeleted) =
        copy(updatedAt = now, syncStatus = SyncStatus.PENDING, isDeleted = deleted)

    companion object {
        fun new(now: Long) = SyncColumns(createdAt = now, updatedAt = now)
    }
}

@Entity(tableName = "profiles", indices = [Index("sync_status")])
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "start_date") val startDate: LocalDate,
    @ColumnInfo(name = "review_time") val reviewTime: LocalTime,
    @ColumnInfo(name = "birth_date") val birthDate: LocalDate?,
    @ColumnInfo(name = "life_horizon_years") val lifeHorizonYears: Int,
    /** Usuario de Supabase al que se vincula el perfil local (Fase 3). */
    @ColumnInfo(name = "remote_user_id") val remoteUserId: String? = null,
    @Embedded val sync: SyncColumns,
)

@Entity(
    tableName = "habits",
    foreignKeys = [ForeignKey(entity = ProfileEntity::class, parentColumns = ["id"], childColumns = ["profile_id"])],
    indices = [Index("profile_id"), Index("sync_status")],
)
data class HabitEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    val title: String,
    val area: Area,
    val type: HabitType,
    /** Minutos que suma al cumplirlo (5 a 240). Cada registro congela los suyos. */
    val minutes: Int,
    @ColumnInfo(name = "template_key") val templateKey: String?,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "created_on") val createdOn: LocalDate,
    @ColumnInfo(name = "archived_on") val archivedOn: LocalDate?,
    /** Hora por defecto `HH:mm`, o `null` si no tiene (v6, D-028). No versionada. */
    @ColumnInfo(name = "start_time") val startTime: LocalTime? = null,
    /**
     * Cambio pendiente de «Prepara el mes» (v7, D-031): desde [pendingFrom], **solo los campos que se
     * cambiaron** (`null` = sin cambio); [pendingClearTime] = quitar la hora. Nunca se aplica
     * reescribiendo la fila: cada fecha lo resuelve (`habitOn`). Viaja con el hábito.
     */
    @ColumnInfo(name = "pending_from") val pendingFrom: LocalDate? = null,
    @ColumnInfo(name = "pending_title") val pendingTitle: String? = null,
    @ColumnInfo(name = "pending_area") val pendingArea: Area? = null,
    @ColumnInfo(name = "pending_type") val pendingType: HabitType? = null,
    @ColumnInfo(name = "pending_minutes") val pendingMinutes: Int? = null,
    @ColumnInfo(name = "pending_start_time") val pendingStartTime: LocalTime? = null,
    @ColumnInfo(name = "pending_clear_time", defaultValue = "0") val pendingClearTime: Boolean = false,
    /** Su aviso suena como alarma (v11, D-042). No versionado ni pendiente: vale desde que se cambia. */
    @ColumnInfo(defaultValue = "0") val alarm: Boolean = false,
    @Embedded val sync: SyncColumns,
) {
    /** La fila con los campos editables de [habit] (título, área, tipo, minutos, hora, archivo y pendiente). */
    fun withValues(habit: Habit, now: Long) = copy(
        title = habit.title,
        area = habit.area,
        type = habit.type,
        minutes = habit.minutes,
        startTime = habit.startTime,
        archivedOn = habit.archivedOn,
        pendingFrom = habit.pending?.from,
        pendingTitle = habit.pending?.title,
        pendingArea = habit.pending?.area,
        pendingType = habit.pending?.type,
        pendingMinutes = habit.pending?.minutes,
        pendingStartTime = habit.pending?.startTime,
        pendingClearTime = habit.pending?.clearTime == true,
        sync = sync.touched(now),
    )
}

/**
 * Plan de un hábito para un día (v6, D-028). Id UUIDv5 de (hábito, día), como los registros: dos
 * dispositivos que planifiquen el mismo hábito el mismo día convergen en la misma fila. Sin CASCADE.
 */
@Entity(
    tableName = "habit_day_plans",
    foreignKeys = [ForeignKey(entity = HabitEntity::class, parentColumns = ["id"], childColumns = ["habit_id"])],
    indices = [Index(value = ["habit_id", "local_date"], unique = true), Index("sync_status")],
)
data class HabitDayPlanEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "habit_id") val habitId: String,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "start_time") val startTime: LocalTime?,
    @ColumnInfo(name = "clear_time") val clearTime: Boolean,
    val minutes: Int?,
    val skipped: Boolean,
    @Embedded val sync: SyncColumns,
) {
    fun toDomain() = DayPlan(habitId, localDate, startTime, clearTime, minutes, skipped)
}

/**
 * Versión de la programación de un hábito (D-002). Id UUIDv5 de (hábito, fecha efectiva).
 * Días fijos en [daysOfWeek], o «N veces por semana» en [timesPerWeek] (y [daysOfWeek] vacío).
 */
@Entity(
    tableName = "habit_schedules",
    foreignKeys = [ForeignKey(entity = HabitEntity::class, parentColumns = ["id"], childColumns = ["habit_id"])],
    indices = [Index(value = ["habit_id", "effective_from"], unique = true), Index("sync_status")],
)
data class HabitScheduleEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "habit_id") val habitId: String,
    @ColumnInfo(name = "effective_from") val effectiveFrom: LocalDate,
    @ColumnInfo(name = "days_of_week") val daysOfWeek: Set<DayOfWeek>,
    @ColumnInfo(name = "times_per_week") val timesPerWeek: Int?,
    @Embedded val sync: SyncColumns,
)

/** Hábito cumplido (o evitado) en un día local. Id UUIDv5 de (hábito, día). Sin CASCADE. */
@Entity(
    tableName = "habit_logs",
    foreignKeys = [ForeignKey(entity = HabitEntity::class, parentColumns = ["id"], childColumns = ["habit_id"])],
    indices = [
        Index(value = ["habit_id", "local_date"], unique = true),
        Index("local_date"),
        Index("sync_status"),
    ],
)
data class HabitLogEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "habit_id") val habitId: String,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    /** Minutos congelados al marcar. */
    val minutes: Int,
    @ColumnInfo(name = "area_at_log") val areaAtLog: Area,
    @ColumnInfo(name = "logged_from_review") val loggedFromReview: Boolean,
    @Embedded val sync: SyncColumns,
)

/** Revisión matutina confirmada. Id UUIDv5 de (perfil, día revisado). No suma tiempo. */
@Entity(
    tableName = "morning_reviews",
    foreignKeys = [ForeignKey(entity = ProfileEntity::class, parentColumns = ["id"], childColumns = ["profile_id"])],
    indices = [Index(value = ["profile_id", "local_date"], unique = true), Index("sync_status")],
)
data class MorningReviewEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    /** Día revisado (el anterior al de la revisión). */
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "sleep_hours") val sleepHours: Float?,
    /** Sin uso desde la v7 (D-031): «lo mejor del día» vive en `day_notes`. Se conserva, no se borra. */
    @ColumnInfo(name = "memorable_moment") val memorableMoment: String? = null,
    /** Ánimo 1 a 5 de la mañana de la revisión (v8, D-035); `null` en las anteriores. Privado: nunca se sube. */
    val mood: Int? = null,
    @Embedded val sync: SyncColumns,
)

/**
 * Hábito con todas sus versiones de programación, leído en **una sola consulta** `@Transaction`
 * (`HabitDao.observeWithSchedules`): nunca se observa un hábito sin las versiones escritas en la
 * misma transacción. No es una tabla: no cambia el esquema.
 */
data class HabitWithScheduleRows(
    @Embedded val habit: HabitEntity,
    @Relation(parentColumn = "id", entityColumn = "habit_id")
    val schedules: List<HabitScheduleEntity>,
)

fun ProfileEntity.toDomain() = Profile(
    id = id,
    name = name,
    startDate = startDate,
    reviewTime = reviewTime,
    birthDate = birthDate,
    lifeHorizonYears = lifeHorizonYears,
)

fun HabitEntity.toDomain() = Habit(
    id = id,
    title = title,
    area = area,
    type = type,
    minutes = minutes,
    createdOn = createdOn,
    archivedOn = archivedOn,
    sortOrder = sortOrder,
    templateKey = templateKey,
    startTime = startTime,
    pending = pendingChange(),
    alarm = alarm,
)

/** El cambio pendiente de la fila, o `null` si no hay (o si no cambia ningún campo). */
private fun HabitEntity.pendingChange(): PendingHabitChange? {
    val from = pendingFrom ?: return null
    return PendingHabitChange(
        from = from,
        title = pendingTitle,
        area = pendingArea,
        type = pendingType,
        minutes = pendingMinutes,
        startTime = pendingStartTime,
        clearTime = pendingClearTime,
    ).takeUnless { it.isEmpty }
}

fun HabitScheduleEntity.toDomain() = HabitSchedule(
    habitId = habitId,
    effectiveFrom = effectiveFrom,
    cadence = timesPerWeek?.let { Cadence.TimesPerWeek(it) } ?: Cadence.Days(daysOfWeek),
)

/** Columnas `days_of_week` y `times_per_week` de una cadencia. */
fun Cadence.toColumns(): Pair<Set<DayOfWeek>, Int?> = when (this) {
    is Cadence.Days -> days to null
    is Cadence.TimesPerWeek -> emptySet<DayOfWeek>() to times
}

fun HabitLogEntity.toDomain() = HabitLog(
    habitId = habitId,
    localDate = localDate,
    minutes = minutes,
    areaAtLog = areaAtLog,
    createdAtMillis = sync.createdAt,
)

fun MorningReviewEntity.toDomain() = MorningReview(reviewedDate = localDate, sleepHours = sleepHours, mood = mood)

/** `@Relation` no filtra ni ordena: se quitan los tombstones y se ordena como hacía la consulta de la tabla. */
fun HabitWithScheduleRows.toDomain() = HabitWithSchedules(
    habit = habit.toDomain(),
    schedules = schedules.filter { !it.sync.isDeleted }.sortedBy { it.effectiveFrom }.map { it.toDomain() },
)

/**
 * Frase del yo futuro de un área y su meta en horas (Fase 4). Tabla **local**, sin columnas de
 * sincronización: estos datos nunca se suben (D-023, punto 6; D-024, punto 4). Una fila por área.
 */
@Entity(tableName = "future_self")
data class FutureSelfEntity(
    @PrimaryKey val area: Area,
    val phrase: String,
    @ColumnInfo(name = "goal_hours") val goalHours: Int,
) {
    fun toDomain() = FutureSelf(area, phrase, goalHours)
}
