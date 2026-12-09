package com.isiteki.app.testing

import com.isiteki.app.domain.repository.FocusEvent
import com.isiteki.app.domain.repository.FocusNotifier
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.FocusStartResult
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
