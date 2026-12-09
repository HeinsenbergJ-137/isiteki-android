package com.isiteki.app.testing

import com.isiteki.app.domain.repository.FocusEndAlarm
import com.isiteki.app.domain.repository.FocusNotificationPoster
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.FocusStartResult
import com.isiteki.app.domain.rules.FocusCheck
import com.isiteki.app.domain.rules.FocusNotificationView
import com.isiteki.app.domain.rules.FocusRef
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.usecase.FocusSync
import com.isiteki.app.domain.usecase.StartFocus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.TimeZone

/** Sesión de enfoque en memoria, con las mismas reglas que DataStore: una a la vez. */
class FakeFocusRepository(initial: FocusSession? = null) : FocusRepository {
    val session = MutableStateFlow(initial)
    val oneMinute = MutableStateFlow(false)

    /** Se ejecuta al entrar en la escritura de [start], antes de la comprobación final (carreras). */
    var beforeStartCommit: suspend () -> Unit = {}

    override fun observe(): Flow<FocusSession?> = session

    override suspend fun start(session: FocusSession, recheck: suspend () -> FocusCheck): FocusStartResult {
        beforeStartCommit()
        this.session.value?.let { return FocusStartResult.Busy(it) }
        val check = recheck()
        if (check != FocusCheck.OK) return FocusStartResult.Rejected(check)
        this.session.value = session
        return FocusStartResult.Started(session)
    }

    override suspend fun update(change: (FocusSession) -> FocusSession?): FocusSession? {
        val current = session.value ?: return null
        return change(current)?.also { session.value = it }
    }

    override suspend fun end(sessionId: String) {
        if (session.value?.id == sessionId) session.value = null
    }

    override fun observeOneMinute(): Flow<Boolean> = oneMinute
}

/** Notificaciones del enfoque en memoria: la fijada, el aviso de fin, su resultado y el orden de las llamadas. */
class FakeFocusPoster : FocusNotificationPoster {
    var ongoing: FocusNotificationView? = null
    var ongoingRef: FocusRef? = null

    /** Aviso de fin visible: título y si sonó. */
    var end: Pair<String, Boolean>? = null
    var endRef: FocusRef? = null
    var endResult: Pair<String, String>? = null

    /** Llamadas en orden (`showOngoing`, `cancelOngoing`…). */
    val calls = mutableListOf<String>()

    override fun showOngoing(ref: FocusRef, view: FocusNotificationView) {
        calls += "showOngoing"
        ongoing = view
        ongoingRef = ref
    }

    override fun cancelOngoing() {
        calls += "cancelOngoing"
        ongoing = null
        ongoingRef = null
    }

    override fun showEnd(ref: FocusRef, title: String, sound: Boolean) {
        calls += "showEnd"
        end = title to sound
        endRef = ref
    }

    override fun showEndResult(title: String, text: String) {
        calls += "showEndResult"
        end = null
        endResult = title to text
    }

    override fun cancelEnd() {
        calls += "cancelEnd"
        end = null
        endResult = null
    }
}

/** Alarma de fin en memoria: la programada (reloj real y versión de la sesión) o ninguna. */
class FakeFocusEndAlarm : FocusEndAlarm {
    var scheduled: Pair<Long, FocusRef>? = null

    override fun schedule(realAtMillis: Long, ref: FocusRef) {
        scheduled = realAtMillis to ref
    }

    override fun cancel() {
        scheduled = null
    }
}

/** El enfoque completo en memoria: coordinador con sus fakes de Android y el caso de uso de empezar. */
class FocusKit(val focus: FakeFocusRepository, repos: FakeDatabase.Repos, dates: FakeDateProvider) {
    val poster = FakeFocusPoster()
    val alarm = FakeFocusEndAlarm()
    val sync = FocusSync(focus, repos.journal, repos.log, poster, alarm, dates, { TimeZone.UTC }, mode = MODE)
    val start = StartFocus(repos.journal, repos.plan, focus, repos.log, sync, dates)

    companion object {
        const val MODE = "REAL"
    }
}
