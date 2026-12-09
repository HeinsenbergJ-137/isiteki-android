package com.isiteki.app.data.repository

import com.isiteki.app.data.local.DayNoteDao
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.domain.model.DayNote
import com.isiteki.app.domain.repository.DayNoteRepository
import com.isiteki.app.domain.repository.DayNoteResult
import com.isiteki.app.domain.rules.DayNoteCheck
import com.isiteki.app.domain.rules.checkDayNote
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

// Implementación Room de «lo mejor del día» (D-031). `day_notes` es local: sin columnas de sync.

class RoomDayNoteRepository(
    private val profileDao: ProfileDao,
    private val reviewDao: MorningReviewDao,
    private val dayNoteDao: DayNoteDao,
    private val tx: TransactionRunner,
    private val dates: DateProvider,
) : DayNoteRepository {

    override fun observeNotes(): Flow<List<DayNote>> = dayNoteDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun setBestOfDay(date: LocalDate, text: String?): DayNoteResult = tx.inTransaction {
        // La ventana se revalida con el reloj de ahora y con el cierre persistido (D-016, D-022).
        val check = checkDayNote(date, dates.currentDate(), reviewedDates(profileDao, reviewDao, date))
        if (check != DayNoteCheck.OK) return@inTransaction DayNoteResult.Rejected(check)
        writeDayNote(dayNoteDao, date, text)
        DayNoteResult.Ok
    }
}
