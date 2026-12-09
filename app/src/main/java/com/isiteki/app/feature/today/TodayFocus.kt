package com.isiteki.app.feature.today

import com.isiteki.app.domain.model.DayPlan
import com.isiteki.app.domain.model.HabitWithSchedules
import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.FocusEvent
import com.isiteki.app.domain.repository.FocusNotifier
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.FocusStartResult
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.rules.FocusCheck
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.checkFocusStart
import com.isiteki.app.domain.rules.focusMinutes
import com.isiteki.app.domain.rules.formatDuration
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.newFocusSession
import com.isiteki.app.domain.time.DateProvider
import com.isiteki.app.domain.time.focusClock
import com.isiteki.app.ui.formatCountdown
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

// Enfoque desde Hoy (D-032): franja de la sesión en curso, botón de «Solo hoy» y arranque.

/** Franja de Hoy mientras hay una sesión: `▶ ENTRENAR` y `24:13`. Abre la pantalla de enfoque. */
data class FocusStripUi(val label: String, val time: String)

/**
 * Botón ancho de «Solo hoy»: `EMPEZAR ENFOQUE · 45 min`, o, con otra sesión en curso,
 * `TERMINA ANTES EL ENFOQUE DE ENTRENAR` (abre la pantalla de enfoque).
 */
data class SoloFocusUi(val label: String)

/** Sesión en curso (o ninguna), el ahora con el que se pinta y `Enfoque de 1 minuto`. */
internal data class FocusSnapshot(val session: FocusSession? = null, val now: Long = 0, val oneMinute: Boolean = false)

/** [FocusSnapshot] cada segundo mientras la sesión corre (`focusClock`); si no, al cambiar. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun focusSnapshots(focus: FocusRepository, dates: DateProvider): Flow<FocusSnapshot> =
    combine(focus.observe(), focus.observeOneMinute(), ::Pair).flatMapLatest { (session, oneMinute) ->
        dates.focusClock(session).map { FocusSnapshot(session, it, oneMinute) }
    }

/** Nombre del hábito de [session] en su día (D-031), o `Enfoque` si ya no existe. */
internal fun focusTitle(session: FocusSession, j: Journal): String =
    j.habits.firstOrNull { it.habit.id == session.habitId }?.let { habitOn(it.habit, session.date).title } ?: "Enfoque"

/** Franja de Hoy, o `null` sin sesión. En pausa, `‖` en lugar de `▶`. */
internal fun focusStripUi(snap: FocusSnapshot, j: Journal): FocusStripUi? {
    val session = snap.session ?: return null
    val mark = if (session.isPaused) "‖" else "▶"
    return FocusStripUi("$mark ${focusTitle(session, j).uppercase()}", formatCountdown(session.remaining(snap.now)))
}

/** Botón de enfoque de «Solo hoy» de [item] hoy con su [plan], o `null` si ya está hecho. */
internal fun soloFocusUi(item: HabitWithSchedules, plan: DayPlan?, done: Boolean, snap: FocusSnapshot, j: Journal): SoloFocusUi? {
    if (done) return null
    val current = snap.session
    return when {
        current == null -> SoloFocusUi("EMPEZAR ENFOQUE · ${formatDuration(focusMinutes(item, plan, j.today, snap.oneMinute).toLong())}")
        current.habitId == item.habit.id -> SoloFocusUi("VOLVER AL ENFOQUE")
        else -> SoloFocusUi("TERMINA ANTES EL ENFOQUE DE ${focusTitle(current, j).uppercase()}")
    }
}

/** Qué hace Hoy tras pedir un enfoque. */
internal sealed interface FocusStart {
    /** Se abre la pantalla de enfoque (la sesión nueva o la que ya corría). */
    data object Open : FocusStart

    data class Notice(val text: String) : FocusStart
}

/** Empieza enfoques desde «Solo hoy» (D-032). */
internal class TodayFocusStarter(
    private val journal: JournalRepository,
    private val plans: DayPlanRepository,
    private val focus: FocusRepository,
    private val notifier: FocusNotifier,
    private val dates: DateProvider,
) {
    /**
     * Empieza un enfoque de [habitId] hoy si el dominio lo permite ([checkFocusStart]). Con otra
     * sesión en curso no empieza nada: se abre la que corre, para terminarla antes.
     */
    suspend fun start(habitId: String): FocusStart {
        val j = journal.observe().first()
        val today = dates.currentDate()
        val item = j.habits.firstOrNull { it.habit.id == habitId }
        val check = checkFocusStart(item, today, today, j.logs, focus.observe().first())
        if (item == null || check != FocusCheck.OK) return startNotice(check)
        val plan = plans.observePlans().first().firstOrNull { it.habitId == habitId && it.localDate == today }
        val session = newFocusSession(item, plan, today, dates.nowMillis(), focus.observeOneMinute().first())
        val result = focus.start(session)
        if (result is FocusStartResult.Started) notifier.onFocus(FocusEvent.STARTED, result.session, habitOn(item.habit, today).title)
        return FocusStart.Open
    }

    private fun startNotice(check: FocusCheck): FocusStart = when (check) {
        FocusCheck.OK, FocusCheck.BUSY -> FocusStart.Open
        FocusCheck.LOGGED -> FocusStart.Notice("Ya está hecho.")
        FocusCheck.NOT_DUE, FocusCheck.NOT_TODAY -> FocusStart.Notice("Hoy no toca.")
    }
}
