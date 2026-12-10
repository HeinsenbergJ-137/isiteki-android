package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitDayPlanDao
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.repository.DoneResult
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.checkLog
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

// Implementación Room. Las reglas las decide `domain`; aquí solo se aplican dentro de
// transacciones y se traducen a filas con columnas de sync (D-001).

class RoomHabitLogRepository(
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val scheduleDao: HabitScheduleDao,
    private val logDao: HabitLogDao,
    private val reviewDao: MorningReviewDao,
    private val planDao: HabitDayPlanDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
    private val milestones: MilestoneLedger,
) : HabitLogRepository {

    override fun observeLogs(): Flow<List<HabitLog>> =
        logDao.observeActive().map { list -> list.map { it.toDomain() } }

    override suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult = when (val r = write(habitId, date, done)) {
        is DoneResult.Created, DoneResult.AlreadyDone -> LogResult.Ok
        is DoneResult.Rejected -> LogResult.Rejected(r.reason)
        DoneResult.UnknownHabit -> LogResult.UnknownHabit
    }

    override suspend fun markDone(habitId: String, date: LocalDate): DoneResult = write(habitId, date, done = true)

    /** Escribe y devuelve [DoneResult.Created] solo si esta llamada creó el registro. */
    private suspend fun write(habitId: String, date: LocalDate, done: Boolean): DoneResult = try {
        tx.inTransaction {
            val item = loadHabit(habitDao, scheduleDao, habitId) ?: return@inTransaction DoneResult.UnknownHabit
            val reviewed = reviewedDates(profileDao, reviewDao, date)
            // Hoy o ayer abierto (D-016), comprobado con el reloj dentro de la transacción...
            val check = checkLog(item, date, dates.currentDate(), reviewed)
            if (check != LogCheck.OK) return@inTransaction DoneResult.Rejected(check)
            // Hitos antes y después de escribir, en la misma transacción (D-034): la siembra va antes
            // del registro y lo nuevo al final es solo lo que cruzó este registro.
            milestones.update()
            val created = writeLog(logDao, planDao, item, date, done, fromReview = false, now = dates.nowMillis())
            // ...y otra vez al terminar: si la ventana de [date] se cerró a mitad de la escritura
            // (corrección de ayer empezada a las 23:59:59), se deshace todo.
            val after = checkLog(item, date, dates.currentDate(), reviewed)
            if (after != LogCheck.OK) throw WindowClosed(after)
            milestones.update()
            created?.let { DoneResult.Created(it) } ?: DoneResult.AlreadyDone
        }
    } catch (e: WindowClosed) {
        DoneResult.Rejected(e.reason)
    }

    /** Aborta la transacción para que Room la deshaga. */
    private class WindowClosed(val reason: LogCheck) : RuntimeException()
}
