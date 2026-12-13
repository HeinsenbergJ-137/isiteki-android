package com.isiteki.app

import android.content.Context
import com.isiteki.app.data.reminders.AlarmReminderScheduler
import com.isiteki.app.data.reminders.PowerBatteryOptimization
import com.isiteki.app.data.reminders.ReminderNotifier
import com.isiteki.app.domain.repository.BatteryOptimization
import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.usecase.ReminderActions
import com.isiteki.app.domain.usecase.RescheduleReminders
import com.isiteki.app.reminders.AlarmActivity
import com.isiteki.app.reminders.ReminderReceiver
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * Avisos (D-029) del contenedor [c]. Separado de `AppContainer` por tamaño (ARCHITECTURE.md §6.3);
 * se usa a través de sus propiedades.
 */
class ReminderContainer(private val c: AppContainer, private val appContext: Context) {
    /** Alarmas de AlarmManager: comunes a los dos modos (los ids programados se guardan aparte). */
    val scheduler: ReminderScheduler by lazy { AlarmReminderScheduler(appContext, ReminderReceiver::class.java, c.mode.name) }

    val notifier: ReminderNotifier by lazy {
        ReminderNotifier(appContext, ReminderReceiver::class.java, AlarmActivity::class.java, c.mode.name) {
            scheduler.canScheduleExact()
        }
    }

    /** Optimización de batería del sistema, para la línea de Ajustes > Avisos (D-038). */
    val battery: BatteryOptimization by lazy { PowerBatteryOptimization(appContext) }

    /** Calcula y programa los avisos con los datos y la fecha (simulada o no) de este modo. */
    val reschedule: RescheduleReminders by lazy {
        RescheduleReminders(
            c.journalRepository,
            c.dayPlanRepository,
            c.taskRepository,
            c.settingsRepository,
            c.dateProvider,
            scheduler,
            zone = { TimeZone.currentSystemDefault() },
            offsetDays = { c.dateProvider.simulatedOffsetDays },
            realNow = { Instant.fromEpochMilliseconds(c.dateProvider.realNowMillis()) },
            mode = c.mode.name,
        )
    }

    val actions: ReminderActions by lazy {
        ReminderActions(c.dayPlanRepository, c.habitLogRepository, c.taskRepository, reschedule) { TimeZone.currentSystemDefault() }
    }
}
