package com.isiteki.app.testing

import com.isiteki.app.domain.repository.FocusEndAlarm
import com.isiteki.app.domain.repository.FocusEvent
import com.isiteki.app.domain.repository.FocusNotificationPoster
import com.isiteki.app.domain.repository.FocusNotifier
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.FocusStartResult
import com.isiteki.app.domain.rules.FocusNotificationView
import com.isiteki.app.domain.rules.FocusSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Sesión de enfoque en memoria, con las mismas reglas que DataStore: una a la vez. */
class FakeFocusRepository(initial: FocusSession? = null) : FocusRepository {
    val session = MutableStateFlow(initial)
    val oneMinute = MutableStateFlow(false)

    override fun observe(): Flow<FocusSession?> = session

    override suspend fun start(session: FocusSession): FocusStartResult {
        this.session.value?.let { return FocusStartResult.Busy(it) }
        this.session.value = session
        return FocusStartResult.Started(session)
    }

    override suspend fun update(habitId: String, change: (FocusSession) -> FocusSession): FocusSession? {
        val current = session.value?.takeIf { it.habitId == habitId } ?: return null
        return change(current).also { session.value = it }
    }

    override suspend fun end(habitId: String) {
        if (session.value?.habitId == habitId) session.value = null
    }

    override fun observeOneMinute(): Flow<Boolean> = oneMinute
}

/** Notificación del enfoque en memoria: qué eventos llegaron y con qué título. */
class FakeFocusNotifier : FocusNotifier {
    val events = mutableListOf<Pair<FocusEvent, String>>()

    override fun onFocus(event: FocusEvent, session: FocusSession, habitTitle: String) {
        events += event to habitTitle
    }
}

/** Notificaciones del enfoque en memoria: la fijada, el aviso de fin y su resultado. */
class FakeFocusPoster : FocusNotificationPoster {
    var ongoing: FocusNotificationView? = null
    var ongoingHabit: String? = null

    /** Aviso de fin visible: título y si sonó. */
    var end: Pair<String, Boolean>? = null
    var endResult: Pair<String, String>? = null

    override fun showOngoing(habitId: String, view: FocusNotificationView) {
        ongoing = view
        ongoingHabit = habitId
    }

    override fun cancelOngoing() {
        ongoing = null
        ongoingHabit = null
    }

    override fun showEnd(habitId: String, title: String, sound: Boolean) {
        end = title to sound
    }

    override fun showEndResult(title: String, text: String) {
        end = null
        endResult = title to text
    }

    override fun cancelEnd() {
        end = null
        endResult = null
    }
}

/** Alarma de fin en memoria: la programada (reloj real, hábito y fin) o ninguna. */
class FakeFocusEndAlarm : FocusEndAlarm {
    var scheduled: Triple<Long, String, Long>? = null

    override fun schedule(realAtMillis: Long, habitId: String, endsAtMillis: Long) {
        scheduled = Triple(realAtMillis, habitId, endsAtMillis)
    }

    override fun cancel() {
        scheduled = null
    }
}
