package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.FocusEndAlarm
import com.isiteki.app.domain.repository.FocusEvent
import com.isiteki.app.domain.repository.FocusNotificationPoster
import com.isiteki.app.domain.repository.FocusNotifier
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.focusLogNotice
import com.isiteki.app.domain.rules.focusNotificationView
import com.isiteki.app.domain.rules.habitDoneConfirmation
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.isCurrentFocusEnd
import com.isiteki.app.domain.rules.realMillis
import com.isiteki.app.domain.rules.shouldSoundFocusEnd
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone

/**
 * Notificación fijada y alarma de fin del enfoque (D-032, etapa 2). Es el [FocusNotifier] de la app:
 * la pantalla de enfoque y Hoy lo llaman en cada cambio, y los botones de la notificación y la
 * alarma entran por sus funciones. Sin servicio en primer plano: la cuenta atrás la lleva el sistema
 * (cronómetro) y una alarma exacta (D-029) avisa del final.
 *
 * Usa los datos y la fecha simulada del modo activo (D-019): la alarma se programa en el reloj real a
 * la misma hora local ([realMillis]) y lleva el [mode] para descartarse si suena en otros datos.
 */
class FocusSync(
    private val focus: FocusRepository,
    private val journal: JournalRepository,
    private val logs: HabitLogRepository,
    private val poster: FocusNotificationPoster,
    private val alarm: FocusEndAlarm,
    private val dates: DateProvider,
    private val zone: () -> TimeZone,
    private val offsetDays: () -> Int = { 0 },
    val mode: String = RescheduleReminders.DEFAULT_MODE,
) : FocusNotifier {

    override fun onFocus(event: FocusEvent, session: FocusSession, habitTitle: String) {
        val now = dates.nowMillis()
        when (event) {
            FocusEvent.STARTED, FocusEvent.RESUMED, FocusEvent.EXTENDED, FocusEvent.PAUSED -> {
                poster.cancelEnd()
                publish(session, habitTitle, now)
            }
            FocusEvent.FINISHED -> showEnd(session, habitTitle, shouldSoundFocusEnd(session, now))
            FocusEvent.ENDED -> clear()
        }
    }

    /**
     * Vuelve a publicar lo que toca para la sesión guardada (al abrir la app, tras reiniciar el
     * móvil): si se quitó la notificación deslizándola, la sesión sigue y la notificación vuelve.
     */
    suspend fun republish() {
        val session = focus.observe().first() ?: return clear()
        val now = dates.nowMillis()
        val title = title(session)
        if (session.isFinished(now)) showEnd(session, title, sound = false) else publish(session, title, now)
    }

    /**
     * Suena la alarma de fin de la sesión de [habitId] que terminaba en [endsAt], programada con los
     * datos de [mode]. Si es de otros datos o la sesión cambió (pausa, `+5 MIN`, cerrada), se ignora.
     */
    suspend fun onAlarm(habitId: String, endsAt: Long, mode: String) {
        if (mode != this.mode) return
        val session = focus.observe().first()
        val now = dates.nowMillis()
        if (isCurrentFocusEnd(session, habitId, endsAt, now) && session != null) {
            poster.cancelOngoing()
            poster.showEnd(session.habitId, title(session), sound = true)
        } else if (session != null && session.habitId == habitId) {
            // La sesión sigue corriendo (alarma adelantada o reloj cambiado): se vuelve a programar.
            republish()
        }
    }

    /** `PAUSAR` / `SEGUIR` desde la notificación. */
    suspend fun togglePause(habitId: String) {
        val now = dates.nowMillis()
        val changed = focus.update(habitId) { if (it.isPaused) it.resume(now) else it.pause(now) } ?: return clear()
        onFocus(if (changed.isPaused) FocusEvent.PAUSED else FocusEvent.RESUMED, changed, title(changed))
    }

    /** `+5 MIN` desde el aviso de fin. */
    suspend fun extend(habitId: String) {
        val now = dates.nowMillis()
        val changed = focus.update(habitId) { it.extend(now) } ?: return clear()
        onFocus(FocusEvent.EXTENDED, changed, title(changed))
    }

    /**
     * `HECHO` desde el aviso de fin: registra por la ruta de siempre (`markDone`: `checkLog` y minutos
     * efectivos congelados, D-015) en el día de la sesión y la cierra. El aviso pasa a `Hecho. +45 min`.
     * Si el día aún no llegó (reloj atrás), la sesión sigue.
     */
    suspend fun done(habitId: String) {
        val session = focus.observe().first()?.takeIf { it.habitId == habitId } ?: return clear()
        val title = title(session)
        val text = when (val result = logs.markDone(habitId, session.date)) {
            is DoneResult.Created -> habitDoneConfirmation(result.minutes)
            DoneResult.AlreadyDone -> habitDoneConfirmation(null)
            DoneResult.UnknownHabit -> null
            is DoneResult.Rejected -> {
                if (result.reason == LogCheck.FUTURE) return poster.showEndResult(title, focusLogNotice(result.reason))
                focusLogNotice(result.reason)
            }
        }
        focus.end(habitId)
        clear()
        text?.let { poster.showEndResult(title, it) }
    }

    private fun publish(session: FocusSession, title: String, now: Long) {
        if (session.isFinished(now)) return showEnd(session, title, sound = false)
        val view = focusNotificationView(session, title, now, zone(), offsetDays())
        poster.showOngoing(session.habitId, view)
        if (session.isPaused) alarm.cancel() else alarm.schedule(view.realEndsAtMillis, session.habitId, session.endsAt(now))
    }

    private fun showEnd(session: FocusSession, title: String, sound: Boolean) {
        alarm.cancel()
        poster.cancelOngoing()
        poster.showEnd(session.habitId, title, sound)
    }

    private fun clear() {
        alarm.cancel()
        poster.cancelOngoing()
        poster.cancelEnd()
    }

    private suspend fun title(session: FocusSession): String = journal.observe().first().habits
        .firstOrNull { it.habit.id == session.habitId }
        ?.let { habitOn(it.habit, session.date).title } ?: "Enfoque"
}
