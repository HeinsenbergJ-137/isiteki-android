package com.isiteki.app.data.repository

import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.HabitScheduleDao
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.model.HabitLog
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.LogResult
import com.isiteki.app.domain.rules.LogCheck
import com.isiteki.app.domain.rules.checkTodayLog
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
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : HabitLogRepository {

    override fun observeLogs(): Flow<List<HabitLog>> =
        logDao.observeActive().map { list -> list.map { it.toDomain() } }

    override suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult = try {
        tx.inTransaction {
            val item = loadHabit(habitDao, scheduleDao, habitId) ?: return@inTransaction LogResult.UnknownHabit
            val today = dates.currentDate()
            // Solo hoy (D-014): ayer se corrige únicamente en la revisión matutina.
            val check = checkTodayLog(item, date, today, reviewedDates(profileDao, reviewDao, date))
            if (check != LogCheck.OK) return@inTransaction LogResult.Rejected(check)
            writeLog(logDao, item, date, done, fromReview = false, now = dates.nowMillis())
            // El instante decisivo es el final de la escritura: si la medianoche cayó mientras se
            // escribía, se deshace todo y el toque se recupera en la revisión (D-014).
            if (dates.currentDate() != today) throw DayChangedDuringWrite()
            LogResult.Ok
        }
    } catch (_: DayChangedDuringWrite) {
        LogResult.Rejected(LogCheck.NOT_TODAY)
    }

    /** Fuerza el rollback de la transacción cuando el día cambia a mitad de la escritura. */
    private class DayChangedDuringWrite : RuntimeException()
}
