package com.isiteki.app.data.repository

import com.isiteki.app.data.local.DayNoteDao
import com.isiteki.app.data.local.HabitDao
import com.isiteki.app.data.local.HabitLogDao
import com.isiteki.app.data.local.MorningReviewDao
import com.isiteki.app.data.local.ProfileDao
import com.isiteki.app.data.local.toDomain
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// Implementación Room de la lectura común de Hoy, Mes y Personaje (ARCHITECTURE.md §3.4).
// Solo traduce filas a modelos de dominio: los cálculos los hacen los ViewModels con `domain/rules`.

class RoomJournalRepository(
    private val dates: DateProvider,
    private val profileDao: ProfileDao,
    private val habitDao: HabitDao,
    private val logDao: HabitLogDao,
    private val reviewDao: MorningReviewDao,
    private val dayNoteDao: DayNoteDao,
) : JournalRepository {

    override fun observe(): Flow<Journal> = combine(
        dates.today,
        profileDao.observe(),
        habitDao.observeWithSchedules(),
        logDao.observeActive(),
        combine(reviewDao.observeAll(), dayNoteDao.observeAll(), ::Pair),
    ) { today, profile, habits, logs, (reviews, notes) ->
        Journal(
            today = today,
            profile = profile?.toDomain(),
            habits = habits.map { it.toDomain() },
            logs = logs.map { it.toDomain() },
            reviews = reviews.map { it.toDomain() },
            notes = notes.map { it.toDomain() },
        )
    }
}
