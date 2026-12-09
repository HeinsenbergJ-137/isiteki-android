package com.isiteki.app.testing

import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.rules.Reminder
import kotlin.time.Instant

/** Alarmas en memoria: qué se programó, qué se canceló y los ids guardados. */
class FakeReminderScheduler(var exact: Boolean = true) : ReminderScheduler {
    var ids: Set<String> = emptySet()

    /** Programadas en la última llamada y antes, por id (la última gana, como AlarmManager). */
    val alarms = mutableMapOf<String, Instant>()
    val scheduledCalls = mutableListOf<String>()
    val cancelled = mutableListOf<String>()
    var refreshAt: Instant? = null

    override fun canScheduleExact(): Boolean = exact

    override suspend fun scheduledIds(): Set<String> = ids

    override suspend fun saveScheduledIds(ids: Set<String>) {
        this.ids = ids
    }

    override fun schedule(reminder: Reminder, at: Instant) {
        alarms[reminder.id] = at
        scheduledCalls += reminder.id
    }

    override fun cancel(id: String) {
        alarms.remove(id)
        cancelled += id
    }

    override fun scheduleRefresh(at: Instant) {
        refreshAt = at
    }

    fun clearCalls() {
        scheduledCalls.clear()
        cancelled.clear()
    }
}
