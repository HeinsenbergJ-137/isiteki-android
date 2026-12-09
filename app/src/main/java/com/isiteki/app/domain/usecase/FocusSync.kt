package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.FocusAction
import com.isiteki.app.domain.repository.FocusEndAlarm
import com.isiteki.app.domain.repository.FocusNotificationPoster
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.rules.FocusCommand
import com.isiteki.app.domain.rules.FocusRef
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.applyFocusCommand
import com.isiteki.app.domain.rules.dismissLiveUpdate
import com.isiteki.app.domain.rules.focusLogNotice
import com.isiteki.app.domain.rules.focusNotificationView
import com.isiteki.app.domain.rules.habitDoneConfirmation
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.isCurrentFocus
import com.isiteki.app.domain.rules.isCurrentFocusEnd
import com.isiteki.app.domain.rules.isSameFocus
import com.isiteki.app.domain.rules.shouldSoundFocusEnd
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** Resultado de `HECHO` en una sesión de enfoque. */
sealed interface FocusDone {
    /** La sesión en curso ya no es la que se veía: no se hizo nada. */
    data object Stale : FocusDone

    data class Logged(val habitId: String, val date: LocalDate, val minutes: Int) : FocusDone

    data object AlreadyDone : FocusDone

    /** El hábito ya no existe: la sesión se cerró sin registrar. */
    data object UnknownHabit : FocusDone

    /** El día no admite la marca ([reason]): la sesión se cierra, salvo con `FUTURE` (reloj atrás). */
    data class Rejected(val reason: LogCheck) : FocusDone
}

/**
 * Coordinador del enfoque (D-032): la única puerta para cambiar la sesión y lo que Android muestra
 * de ella. La pantalla de enfoque, Hoy (con [StartFocus]), el receptor de la notificación y la
 * alarma, y la app al abrirse pasan por aquí. Un [Mutex] ordena cada transición: primero la
 * escritura en DataStore y después la alarma y la notificación de esa misma versión, sin que otra
 * transición se cuele entre medias (revisión de Codex 2). Sin servicio en primer plano: la cuenta
 * atrás la lleva el sistema (cronómetro) y una alarma exacta (D-029) avisa del final.
 *
 * Los eventos de las notificaciones y la alarma llevan la versión que vieron ([FocusRef]) y el
 * [mode] de datos (D-019): si caducaron (otra sesión u otra revisión) o son de otros datos, se
 * descartan sin efectos (Codex 1). La sesión vive en el reloj real: la alarma se programa en su fin.
 */
class FocusSync(
    private val focus: FocusRepository,
    private val journal: JournalRepository,
    private val logs: HabitLogRepository,
    private val poster: FocusNotificationPoster,
    private val alarm: FocusEndAlarm,
    private val dates: DateProvider,
    private val zone: () -> TimeZone,
    val mode: String = RescheduleReminders.DEFAULT_MODE,
) {
    private val lock = Mutex()

    /** Lo que solo se hace con el turno tomado ([exclusive]). */
    inner class Turn internal constructor() {
        /** Publica [session] recién empezada (hábito [title]): notificación fijada y alarma de fin. */
        fun publishStarted(session: FocusSession, title: String) = publishFresh(session, title, dates.realNowMillis())
    }

    private val turn = Turn()

    /** Ejecuta [block] en exclusiva con las demás transiciones. [block] no puede volver a llamar a esta clase. */
    suspend fun <T> exclusive(block: suspend Turn.() -> T): T = lock.withLock { turn.block() }

    /**
     * Vuelve a publicar lo que toca para la sesión guardada (al abrir la app, tras reiniciar el
     * móvil): si se quitó la notificación deslizándola, la sesión sigue y la notificación vuelve. Va
     * en turno: nunca limpia una sesión que otro acaba de empezar.
     */
    suspend fun republish() = lock.withLock {
        val session = current() ?: return@withLock clear()
        val now = dates.realNowMillis()
        val title = title(session)
        if (session.isFinished(now)) showEnd(session, title, sound = false) else publish(session, title, now)
    }

    /**
     * Evento de una notificación o de la alarma, para la versión [ref] y con los datos de [mode].
     * Devuelve si se aplicó: uno caducado o de otros datos no hace nada.
     */
    suspend fun handle(action: FocusAction, ref: FocusRef, mode: String): Boolean {
        if (mode != this.mode) return false
        return when (action) {
            FocusAction.END -> onAlarm(ref)
            FocusAction.PAUSE -> command(ref, FocusCommand.PAUSE) != null
            FocusAction.RESUME -> command(ref, FocusCommand.RESUME) != null
            FocusAction.EXTEND -> command(ref, FocusCommand.EXTEND) != null
            FocusAction.DONE -> doneFromNotice(ref)
            FocusAction.DISMISSED -> liveUpdateDismissed(ref)
        }
    }

    /**
     * `PAUSAR`, `SEGUIR` o `+5 MIN` pedido viendo la versión [ref] ([applyFocusCommand]). Devuelve la
     * sesión nueva y la publica, o `null` si no se aplicó (sin efectos).
     */
    suspend fun command(ref: FocusRef, command: FocusCommand): FocusSession? = lock.withLock {
        val now = dates.realNowMillis()
        val changed = focus.update { applyFocusCommand(it, ref, command, now) } ?: return@withLock null
        publishFresh(changed, title(changed), now)
        changed
    }

    /** El tiempo de la versión [ref] se cumplió con la pantalla de enfoque abierta: aviso de fin. */
    suspend fun onFinished(ref: FocusRef) = lock.withLock {
        val session = current() ?: return@withLock
        val now = dates.realNowMillis()
        if (isCurrentFocusEnd(session, ref, now)) showEnd(session, title(session), shouldSoundFocusEnd(session, now))
    }

    /**
     * `HECHO` desde la app en la sesión [sessionId]: registra por la ruta de siempre (`markDone`:
     * `checkLog` y minutos efectivos congelados, D-015) en el día de la sesión y la cierra.
     */
    suspend fun done(sessionId: String): FocusDone = lock.withLock {
        val session = current()?.takeIf { isSameFocus(it, sessionId) } ?: return@withLock FocusDone.Stale
        markDone(session)
    }

    /** `NO`: cierra la sesión [sessionId] sin registrar. `false` si la sesión en curso es otra. */
    suspend fun close(sessionId: String): Boolean = lock.withLock {
        if (!isSameFocus(current(), sessionId)) return@withLock false
        focus.end(sessionId)
        clear()
        true
    }

    /** Alarma de fin: avisa si es la versión en curso y se cumplió; si aún no (reloj cambiado), reprograma. */
    private suspend fun onAlarm(ref: FocusRef): Boolean = lock.withLock {
        val session = current()?.takeIf { isCurrentFocus(it, ref) } ?: return@withLock false
        val now = dates.realNowMillis()
        val title = title(session)
        if (isCurrentFocusEnd(session, ref, now)) {
            poster.cancelOngoing()
            poster.showEnd(ref, title, sound = true)
        } else {
            publish(session, title, now)
        }
        true
    }

    /** `HECHO` del aviso de fin de la versión [ref]. El aviso pasa a `Hecho. +45 min` o al motivo. */
    private suspend fun doneFromNotice(ref: FocusRef): Boolean = lock.withLock {
        val session = current()?.takeIf { isCurrentFocus(it, ref) } ?: return@withLock false
        val title = title(session)
        val text = when (val result = markDone(session)) {
            is FocusDone.Logged -> habitDoneConfirmation(result.minutes)
            FocusDone.AlreadyDone -> habitDoneConfirmation(null)
            FocusDone.UnknownHabit, FocusDone.Stale -> null
            is FocusDone.Rejected -> focusLogNotice(result.reason)
        }
        text?.let { poster.showEndResult(title, it) }
        true
    }

    /**
     * El usuario quitó la actualización en vivo de la sesión de [ref]: se anota y no se publica nada.
     * Al reabrir la app, [republish] la pone como notificación fija normal (guía de Live Updates).
     */
    private suspend fun liveUpdateDismissed(ref: FocusRef): Boolean = lock.withLock {
        focus.update { dismissLiveUpdate(it, ref.sessionId) } != null
    }

    /** Registra [session] y la cierra; con un día que aún no llega (reloj atrás), sigue. Solo en turno. */
    private suspend fun markDone(session: FocusSession): FocusDone {
        val result = when (val r = logs.markDone(session.habitId, session.date)) {
            is DoneResult.Created -> FocusDone.Logged(session.habitId, session.date, r.minutes)
            DoneResult.AlreadyDone -> FocusDone.AlreadyDone
            DoneResult.UnknownHabit -> FocusDone.UnknownHabit
            is DoneResult.Rejected -> FocusDone.Rejected(r.reason)
        }
        if (result != FocusDone.Rejected(LogCheck.FUTURE)) {
            focus.end(session.id)
            clear()
        }
        return result
    }

    /** Publica una versión nueva: quita el aviso de fin anterior y pone la fijada. */
    private fun publishFresh(session: FocusSession, title: String, now: Long) {
        poster.cancelEnd()
        publish(session, title, now)
    }

    private fun publish(session: FocusSession, title: String, now: Long) {
        if (session.isFinished(now)) return showEnd(session, title, sound = false)
        val view = focusNotificationView(session, title, now, zone())
        poster.showOngoing(session.ref, view)
        if (session.isPaused) alarm.cancel() else alarm.schedule(view.realEndsAtMillis, session.ref)
    }

    private fun showEnd(session: FocusSession, title: String, sound: Boolean) {
        alarm.cancel()
        poster.cancelOngoing()
        poster.showEnd(session.ref, title, sound)
    }

    private fun clear() {
        alarm.cancel()
        poster.cancelOngoing()
        poster.cancelEnd()
    }

    private suspend fun current(): FocusSession? = focus.observe().first()

    private suspend fun title(session: FocusSession): String = journal.observe().first().habits
        .firstOrNull { it.habit.id == session.habitId }
        ?.let { habitOn(it.habit, session.date).title } ?: "Enfoque"
}
