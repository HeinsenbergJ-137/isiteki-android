package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.REMINDER_WINDOW_HOURS
import com.isiteki.app.domain.rules.Reminder
import com.isiteki.app.domain.rules.ReminderInput
import com.isiteki.app.domain.rules.ReminderSettings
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
 * externo, las alarmas. Se llama al arrancar, cuando cambian hábitos, planes, registros, revisiones o
 * ajustes ([inputs]), al sonar cada alarma y con los eventos del sistema (reinicio, hora, zona).
 *
 * @param zone zona horaria vigente, leída en cada cálculo (un cambio de zona mueve los instantes).
 * @param offsetDays días de la fecha simulada (0 con los datos reales): los avisos se calculan en el
 * día simulado y la alarma se programa en el reloj real, a la misma hora local.
 */
class RescheduleReminders(
    private val journal: JournalRepository,
    private val plans: DayPlanRepository,
    private val settings: SettingsRepository,
    private val dates: DateProvider,
    private val scheduler: ReminderScheduler,
    private val zone: () -> TimeZone,
    private val offsetDays: () -> Int = { 0 },
) {
    /** Lo que decide los avisos; emite de nuevo con cada cambio de datos, de ajustes o de día. */
    fun inputs(): Flow<ReminderInput> = combine(journal.observe(), plans.observePlans(), settings.observe()) { j, p, s ->
        ReminderInput(j.profile, j.habits, p, j.logs, j.reviews, s.toReminderSettings())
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
     * una alarma en ventana (sin «Avisos puntuales») puede llegar unos minutos tarde.
     */
    suspend fun apply(input: ReminderInput): List<Reminder> = lock.withLock {
        val now = currentInstant()
        val zone = zone()
        val offset = offsetDays()
        val live = window(now, input)
        val upcoming = live.filter { it.at > now }
        val keep = live.map { it.id }.toSet()
        (scheduler.scheduledIds() - keep).forEach(scheduler::cancel)
        upcoming.forEach { scheduler.schedule(it, shiftDays(it.at, -offset, zone)) }
        scheduler.saveScheduledIds(keep)
        scheduler.scheduleRefresh(shiftDays(now + REFRESH_HOURS.hours, -offset, zone))
        upcoming
    }

    /**
     * El aviso [id] de [date] si sigue vigente al sonar (hábito sin registrar, revisión aún
     * pendiente...); `null` si ya no toca o es de otros datos (otro modo).
     */
    suspend fun find(id: String, date: LocalDate): Reminder? = remindersOn(date, zone(), inputs().first()).find { it.id == id }

    private fun window(now: Instant, input: ReminderInput): List<Reminder> =
        remindersBetween(now - GRACE, now + REMINDER_WINDOW_HOURS.hours, zone(), input)

    companion object {
        /** Minutos en que un aviso pasado sigue pendiente de sonar: la ventana de una alarma inexacta. */
        val GRACE = 10.minutes

        /** Cada cuánto se recalcula como mínimo, aunque no suene nada. */
        const val REFRESH_HOURS = 12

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
