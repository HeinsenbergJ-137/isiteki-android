package com.isiteki.app.feature.month

import com.isiteki.app.domain.repository.DayNoteRepository
import com.isiteki.app.domain.repository.DayNoteResult
import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.completionMessage
import com.isiteki.app.domain.rules.lateCompletionMessage
import com.isiteki.app.domain.rules.limitBestOfDay
import com.isiteki.app.domain.rules.normalizeBestOfDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Hoja del día de Mes (D-040): se abre desde SEMANA, el calendario de MES o la cuadrícula. Marca por
 * el mismo registro de siempre (el repositorio revalida con `checkLog`) y escribe «Lo mejor del día»
 * con sus reglas (`checkDayNote`).
 */
internal class MonthDayActions(
    private val scope: CoroutineScope,
    private val logs: HabitLogRepository,
    private val dayNotes: DayNoteRepository,
    private val journal: JournalRepository,
    private val transient: MutableStateFlow<MonthTransient>,
    private val state: () -> MonthUiState,
    private val notice: (String) -> Unit,
) {
    private val inFlight = mutableSetOf<String>()

    fun open(date: LocalDate) {
        if (state().loading) return
        transient.update { it.copy(selectedDay = date) }
    }

    fun close() = transient.update { it.copy(selectedDay = null) }

    /** Marca o desmarca un hábito de la hoja; solo los marcables (hoy y ayer abierto). */
    fun toggle(habitId: String, done: Boolean) {
        val sheet = state().daySheet ?: return
        if (sheet.habits.none { it.id == habitId && it.markable }) return
        if (!inFlight.add(habitId)) return
        scope.launch {
            try {
                if (done) {
                    // Solo un registro nuevo se celebra: si ya lo marcó un aviso u otra pantalla, no suma nada.
                    when (val result = logs.markDone(habitId, sheet.date)) {
                        is DoneResult.Created -> markedLine(habitId, sheet.date)?.let(notice)
                        is DoneResult.Rejected -> notice(logCheckText(result.reason))
                        DoneResult.AlreadyDone -> Unit
                        DoneResult.UnknownHabit -> notice(SAVE_FAILED)
                    }
                } else {
                    val result = logs.setDone(habitId, sheet.date, done = false)
                    if (result is LogResult.Rejected) notice(logCheckText(result.reason))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice(SAVE_FAILED)
            } finally {
                inFlight.remove(habitId)
            }
        }
    }

    /**
     * `+45 min a Cuerpo. Esto se queda.` (o `… Tarde, pero cuenta.` si el día ya pasó, D-022), con los
     * minutos y el área congelados en el registro. Sin sonido ni vibración: Mes no celebra en grande.
     */
    private suspend fun markedLine(habitId: String, date: LocalDate): String? {
        val after = journal.observe().first()
        val log = after.logs.firstOrNull { it.habitId == habitId && it.localDate == date } ?: return null
        return if (date < after.today) lateCompletionMessage(log.minutes, log.areaAtLog) else completionMessage(log.minutes, log.areaAtLog)
    }

    /** Guarda «Lo mejor del día» de [date] al salir del campo: hoy, o ayer mientras siga abierto. */
    fun saveBestOfDay(date: LocalDate, text: String) {
        // Con la hoja ya cerrada (se guarda al salir del campo) decide el repositorio (`checkDayNote`).
        val sheet = state().daySheet?.takeIf { it.date == date }
        if (sheet != null && !sheet.bestOfDayEditable) return
        val value = normalizeBestOfDay(limitBestOfDay(text))
        if (sheet != null && value == sheet.bestOfDay) return
        scope.launch {
            try {
                if (dayNotes.setBestOfDay(date, value) is DayNoteResult.Rejected) notice("Ese día ya está cerrado.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice(SAVE_FAILED)
            }
        }
    }
}

/** Por qué no se pudo marcar desde la hoja del día. */
internal fun logCheckText(check: LogCheck): String = when (check) {
    LogCheck.OK -> SAVE_FAILED
    LogCheck.FUTURE -> "Ese día aún no ha llegado."
    LogCheck.OUT_OF_WINDOW -> "Ese día ya está cerrado."
    LogCheck.DAY_CLOSED_BY_REVIEW -> "Ese día ya está cerrado."
    LogCheck.NOT_SCHEDULED -> "Ese día no tocaba."
}
