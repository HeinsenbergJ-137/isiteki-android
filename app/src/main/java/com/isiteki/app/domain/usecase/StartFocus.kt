package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.FocusStartResult
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.rules.FocusCheck
import com.isiteki.app.domain.rules.FocusSession
import com.isiteki.app.domain.rules.checkFocusStart
import com.isiteki.app.domain.rules.habitOn
import com.isiteki.app.domain.rules.newFocusSession
import com.isiteki.app.domain.rules.randomId
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate

/**
 * Empieza un enfoque (D-032) desde «Solo hoy» o desde el botón `EMPEZAR` del aviso de un hábito
 * (D-029). Coordina el diario, el plan del día, la sesión y su notificación (ARCHITECTURE.md §3.3),
 * en el turno de [FocusSync]: la escritura y la publicación no se cruzan con otra transición.
 *
 * El día y el instante de inicio se leen juntos y se revalidan dentro de la escritura final
 * (revisión de Codex 5): si el día cambió mientras tanto (también si `EMPEZAR` traía una fecha que
 * ya pasó) o el hábito se registró desde otra pantalla, no se guarda la sesión.
 */
class StartFocus(
    private val journal: JournalRepository,
    private val plans: DayPlanRepository,
    private val focus: FocusRepository,
    private val logs: HabitLogRepository,
    private val sync: FocusSync,
    private val dates: DateProvider,
) {
    /**
     * Empieza un enfoque de [habitId] en [date] (hoy por defecto) si el dominio lo permite
     * ([checkFocusStart]) y devuelve la comprobación: `OK` si empezó; `BUSY` si ya había una sesión
     * (no se toca: quien llama abre la que corre); el resto, sin cambios.
     */
    suspend fun start(habitId: String, date: LocalDate? = null): FocusCheck = sync.exclusive { begin(habitId, date) }

    private suspend fun FocusSync.Turn.begin(habitId: String, date: LocalDate?): FocusCheck {
        val j = journal.observe().first()
        val today = dates.currentDate()
        val now = dates.realNowMillis()
        val item = j.habits.firstOrNull { it.habit.id == habitId }
        val check = checkFocusStart(item, date ?: today, today, j.logs, focus.observe().first())
        if (item == null || check != FocusCheck.OK) return check
        val plan = plans.observePlans().first().firstOrNull { it.habitId == habitId && it.localDate == today }
        val session = newFocusSession(item, plan, today, now, focus.observeOneMinute().first(), randomId())
        return when (val result = focus.start(session) { recheck(session) }) {
            is FocusStartResult.Started -> {
                publishStarted(result.session, habitOn(item.habit, today).title)
                FocusCheck.OK
            }
            is FocusStartResult.Busy -> FocusCheck.BUSY
            is FocusStartResult.Rejected -> result.check
        }
    }

    /**
     * Comprobación final, dentro de la escritura de la sesión: sigue siendo su día y el hábito sigue
     * sin registrar (se lee el registro del repositorio, no el diario ya leído).
     */
    private suspend fun recheck(session: FocusSession): FocusCheck = when {
        dates.currentDate() != session.date -> FocusCheck.NOT_TODAY
        logs.observeLogs().first().any { it.habitId == session.habitId && it.localDate == session.date } -> FocusCheck.LOGGED
        else -> FocusCheck.OK
    }
}
