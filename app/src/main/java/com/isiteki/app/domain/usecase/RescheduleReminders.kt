package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.repository.TaskRepository
import com.isiteki.app.domain.rules.REMINDER_WINDOW_HOURS
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.ReminderInput
import com.isiteki.app.domain.rules.ReminderSettings
import com.isiteki.app.domain.rules.isCurrentDelivery
import com.isiteki.app.domain.rules.isTaskReminderDay
import com.isiteki.app.domain.rules.nextOccurrence
import com.isiteki.app.domain.rules.occurrencesOf
import com.isiteki.app.domain.rules.realAlarmInstant
import com.isiteki.app.domain.rules.remindersBetween
import com.isiteki.app.domain.rules.remindersOn
import com.isiteki.app.domain.rules.shiftDays
import com.isiteki.app.domain.rules.upcomingReminders
import com.isiteki.app.domain.time.DateProvider
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Programa las alarmas de los avisos de las próximas 36 h (D-029) con los datos del modo activo
 * (D-019). Es un caso de uso (ARCHITECTURE.md §3.3): coordina varios repositorios con un sistema
 * externo, las alarmas. Se llama al arrancar, cuando cambian hábitos, planes, registros, revisiones,
 * tareas o ajustes ([inputs]), al sonar cada alarma y con los eventos del sistema (reinicio, hora, zona).
 *
 * @param zone zona horaria vigente, leída en cada cálculo (un cambio de zona mueve los instantes).
 * @param offsetDays días de la fecha simulada (0 con los datos reales): los avisos se calculan en el
 * día simulado y la alarma se programa en el reloj real, a la misma hora local ([realAlarmInstant]).
 * @param realNow ahora en el reloj real (sin fecha simulada). Por defecto, el ahora del modo movido
 * [offsetDays] días atrás (basta sin fecha simulada).
 * @param mode modo de datos de este contenedor (D-019): una alarma de otro modo no se muestra.
 */
class RescheduleReminders(
    private val journal: JournalRepository,
    private val plans: DayPlanRepository,
    private val tasks: TaskRepository,
    private val settings: SettingsRepository,
    private val dates: DateProvider,
    private val scheduler: ReminderScheduler,
    val zone: () -> TimeZone,
    private val offsetDays: () -> Int = { 0 },
    private val realNow: (() -> Instant)? = null,
    val mode: String = DEFAULT_MODE,
) {
    /** Lo que decide los avisos; emite de nuevo con cada cambio de datos, de ajustes o de día. */
    fun inputs(): Flow<ReminderInput> =
        combine(journal.observe(), plans.observePlans(), tasks.observeTasks(), settings.observe()) { j, p, t, s ->
            ReminderInput(j.profile, j.habits, p, j.logs, j.reviews, s.toReminderSettings(), t)
        }

    /** Ahora, en la línea de tiempo del modo activo (con fecha simulada, la simulada). */
    fun currentInstant(): Instant = Instant.fromEpochMilliseconds(dates.nowMillis())

    /** Avisos de las próximas 36 h, sin programar nada (DEPURACIÓN: `Ver avisos programados`). */
    suspend fun upcoming(): List<Reminder> = upcomingReminders(currentInstant(), zone(), inputs().first())

    /** Reprograma todo con los datos de este momento. */
    suspend operator fun invoke(): List<Reminder> = apply(inputs().first())

    /**
     * Reprograma todo con [input] y devuelve los avisos programados. Cancela las alarmas que ya no
     * tocan (también las del otro modo de datos), programa las que faltan y deja un despertador para
     * que la ventana avance aunque no suene ningún aviso.
     *
     * Un aviso de los últimos [GRACE] minutos que sigue vigente no se cancela ni se vuelve a programar:
     * una alarma en ventana (sin «Avisos puntuales») puede llegar unos minutos tarde. Un aviso cuyo
     * instante real ya pasó (hora repetida con fecha simulada) no se programa.
     */
    suspend fun apply(input: ReminderInput): List<Reminder> = lock.withLock {
        val now = currentInstant()
        val zone = zone()
        val offset = offsetDays()
        val realNow = realNow?.invoke() ?: shiftDays(now, -offset, zone)
        val live = window(now, input)
        // La ventana empieza [GRACE] antes de ahora: en la hora repetida (O-006), un aviso cuya primera
        // ocurrencia cae en esos minutos aún tiene la segunda por delante, y esa es la que se programa.
        val upcoming = live.mapNotNull { r -> if (r.at > now) r else nextOccurrence(r.date, r.time, zone, now)?.let { r.copy(at = it) } }
            .mapNotNull { r -> realAlarmInstant(r.date, r.time, offset, zone, realNow)?.let { r to it } }
        val keep = live.map { it.id }.toSet()
        (scheduler.scheduledIds() - keep).forEach(scheduler::cancel)
        upcoming.forEach { (reminder, at) -> scheduler.schedule(reminder, at) }
        scheduler.saveScheduledIds(keep)
        scheduler.scheduleRefresh(realNow + REFRESH_HOURS.hours)
        upcoming.map { it.first }
    }

    /**
     * El aviso [id] de [date] tal como está ahora (hábito sin registrar, revisión aún pendiente...);
     * `null` si ya no toca.
     */
    suspend fun find(id: String, date: LocalDate): Reminder? = remindersOn(date, zone(), inputs().first()).find { it.id == id }

    /**
     * El aviso [id] de [date] si la alarma que suena (programada para [scheduledAt] en el modo [mode])
     * sigue siendo la vigente ([isCurrentDelivery]): mismo modo de datos, mismo instante y dentro de
     * la tolerancia. `null` si es antigua (el hábito se movió), de otro día o de otros datos.
     */
    suspend fun findDelivery(id: String, date: LocalDate, scheduledAt: Instant, mode: String): Reminder? {
        if (mode != this.mode) return null
        // Un aviso de tarea solo suena en su día (`isTaskReminderDay`): pasada la medianoche ya es una atrasada.
        // En la hora repetida (O-006) el aviso puede estar programado en su segunda ocurrencia.
        val reminder = find(id, date)?.let { r ->
            r.copy(at = occurrencesOf(r.date, r.time, zone()).firstOrNull { it == scheduledAt } ?: r.at)
        }
        return reminder?.takeIf { isCurrentDelivery(scheduledAt, it, currentInstant()) && isTaskReminderDay(it, dates.currentDate()) }
    }

    private fun window(now: Instant, input: ReminderInput): List<Reminder> =
        remindersBetween(now - GRACE, now + REMINDER_WINDOW_HOURS.hours, zone(), input)

    companion object {
        /** Minutos en que un aviso pasado sigue pendiente de sonar: la ventana de una alarma inexacta. */
        val GRACE = 10.minutes

        /** Cada cuánto se recalcula como mínimo, aunque no suene nada. */
        const val REFRESH_HOURS = 12

        /** Modo de datos por defecto (los reales). */
        const val DEFAULT_MODE = "REAL"

        /** Un solo cálculo a la vez en todo el proceso: los dos modos comparten las alarmas. */
        private val lock = Mutex()
    }
}

/** Interruptores de [LocalSettings] que deciden los avisos. */
fun LocalSettings.toReminderSettings(): ReminderSettings = ReminderSettings(
    habitAlarms = habitAlarmsEnabled,
    morning = morningReminder,
    evening = eveningReminder,
    eveningTime = eveningTime,
    hardMode = hardMode,
    plannedDates = plannedDates,
)
