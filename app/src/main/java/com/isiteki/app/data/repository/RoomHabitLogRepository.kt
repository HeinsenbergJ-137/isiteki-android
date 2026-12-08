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
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : HabitLogRepository {

    override fun observeLogs(): Flow<List<HabitLog>> =
        logDao.observeActive().map { list -> list.map { it.toDomain() } }

    override suspend fun setDone(habitId: String, date: LocalDate, done: Boolean): LogResult = tx.inTransaction {
        val item = loadHabit(habitDao, scheduleDao, habitId) ?: return@inTransaction LogResult.UnknownHabit
        val today = dates.currentDate()
        val reviewed = profileDao.get()
            ?.let { reviewDao.find(it.id, date) }
            ?.takeIf { !it.sync.isDeleted }
            ?.let { setOf(date) }
            .orEmpty()
        val check = checkLog(item, date, today, reviewed)
        if (check != LogCheck.OK) return@inTransaction LogResult.Rejected(check)
        writeLog(logDao, item, date, done, fromReview = false, now = dates.nowMillis())
        LogResult.Ok
    }
}
