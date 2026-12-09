package com.isiteki.app.feature.focus

import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.ui.formatClock
import com.isiteki.app.ui.formatCountdown
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** Cómo se sale del enfoque: la pantalla navega al verlo. */
sealed interface FocusExit {
    /** `HECHO` registró [habitId] en [date]: Hoy celebra. */
    data class Logged(val habitId: String, val date: LocalDate) : FocusExit

    /** Sesión cerrada sin registrar (`NO`, día cerrado…), con un aviso para Hoy si hace falta. */
    data class Closed(val notice: String? = null) : FocusExit
}

data class FocusUiState(
    val loading: Boolean = true,
    /** `Entrenar`. */
    val title: String = "",
    /** `24:13`. */
    val countdown: String = "",
    /** Barra de 1 dp, de 0 a 1. */
    val progress: Float = 0f,
    /** `termina a las 07:45`, o `en pausa`. */
    val endsAt: String = "",
    val paused: Boolean = false,
    /** `Tiempo cumplido.` con `HECHO` y `+5 MIN`. */
    val finished: Boolean = false,
    /** Hoja de `TERMINAR`: `Llevas 18 min. ¿Lo marcas como hecho?`; `null` cerrada. */
    val confirm: String? = null,
    /** Escribiendo (`HECHO`, `NO`): los botones no hacen nada. */
    val busy: Boolean = false,
    /** Aviso puntual (error al guardar). */
    val notice: String? = null,
    /** Ya no hay sesión (otra pantalla la cerró): se vuelve atrás. */
    val gone: Boolean = false,
    val exit: FocusExit? = null,
)

/** Estado efímero de la pantalla de enfoque. */
internal data class FocusTransient(
    val confirm: String? = null,
    val busy: Boolean = false,
    val notice: String? = null,
    val exit: FocusExit? = null,
)

/** Estado de la pantalla con la sesión [session] en [now] (epoch ms) y la zona [zone] para la hora de fin. */
internal fun focusUiState(session: FocusSession?, j: Journal, now: Long, t: FocusTransient, zone: TimeZone): FocusUiState {
    if (session == null) {
        return FocusUiState(loading = false, busy = t.busy, gone = !t.busy && t.exit == null, exit = t.exit, notice = t.notice)
    }
    val title = j.habits.firstOrNull { it.habit.id == session.habitId }?.let { habitOn(it.habit, session.date).title } ?: "Enfoque"
    return FocusUiState(
        loading = false,
        title = title,
        countdown = formatCountdown(session.remaining(now)),
        progress = session.progress(now),
        endsAt = if (session.isPaused) "en pausa" else "termina a las ${formatClock(session.endsAt(now), zone)}",
        paused = session.isPaused,
        finished = session.isFinished(now),
        confirm = t.confirm,
        busy = t.busy,
        notice = t.notice,
        exit = t.exit,
    )
}

/** `Llevas 18 min. ¿Lo marcas como hecho?` */
internal fun confirmText(elapsedMinutes: Int): String = "Llevas $elapsedMinutes min. ¿Lo marcas como hecho?"

/** Aviso cuando `HECHO` no puede registrar (D-016): el día de la sesión ya no admite marcas. */
internal fun focusNoticeFor(reason: LogCheck): String = when (reason) {
    LogCheck.OUT_OF_WINDOW -> "Ese día ya está cerrado."
    LogCheck.DAY_CLOSED_BY_REVIEW -> "Ese día ya lo cerraste en la revisión."
    LogCheck.NOT_SCHEDULED -> "Ese hábito no tocaba ese día."
    LogCheck.FUTURE -> "Ese día aún no ha llegado."
    LogCheck.OK -> ""
}
