package com.isiteki.app

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.local.RoomTransactionRunner
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.preferences.PreferencesStore
import com.isiteki.app.data.preferences.isitekiDataStore
import com.isiteki.app.data.repository.RoomHabitLogRepository
import com.isiteki.app.data.repository.RoomHabitRepository
import com.isiteki.app.data.repository.RoomJournalRepository
import com.isiteki.app.data.repository.RoomMorningReviewRepository
import com.isiteki.app.data.repository.RoomProfileRepository
import com.isiteki.app.data.time.SystemDateProvider
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.MorningReviewRepository
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Contenedor de dependencias manual (sin Hilt ni Koin). Todo se crea de forma perezosa.
 * Los ViewModels solo ven las interfaces de `domain.repository`.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Ámbito de la app: vive tanto como el proceso. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: IsitekiDatabase by lazy { IsitekiDatabase.build(appContext) }
    val preferences: PreferencesStore by lazy { PreferencesStore(appContext.isitekiDataStore) }

    /** Ajustes locales (modo duro, pistas vistas): la misma instancia de DataStore que [preferences]. */
    val settingsRepository: SettingsRepository get() = preferences

    val dateProvider: SystemDateProvider by lazy { SystemDateProvider(appScope) }
    private val tx: TransactionRunner by lazy { RoomTransactionRunner(database) }

    val profileRepository: ProfileRepository by lazy {
        RoomProfileRepository(database.profileDao(), database.habitDao(), database.habitScheduleDao(), tx, dateProvider)
    }

    val habitRepository: HabitRepository by lazy {
        RoomHabitRepository(
            database.profileDao(),
            database.habitDao(),
            database.habitScheduleDao(),
            database.morningReviewDao(),
            tx,
            dateProvider,
        )
    }

    val habitLogRepository: HabitLogRepository by lazy {
        RoomHabitLogRepository(
            database.profileDao(),
            database.habitDao(),
            database.habitScheduleDao(),
            database.habitLogDao(),
            database.morningReviewDao(),
            tx,
            dateProvider,
        )
    }

    val journalRepository: JournalRepository by lazy {
        RoomJournalRepository(
            dateProvider,
            database.profileDao(),
            database.habitDao(),
            database.habitLogDao(),
            database.morningReviewDao(),
        )
    }

    val morningReviewRepository: MorningReviewRepository by lazy {
        RoomMorningReviewRepository(
            database.profileDao(),
            database.habitDao(),
            database.habitScheduleDao(),
            database.habitLogDao(),
            database.morningReviewDao(),
            tx,
            dateProvider,
        )
    }
}

/** Contenedor de la app desde una fábrica de ViewModels (`initializer { container() }`). */
fun CreationExtras.container(): AppContainer = (this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as IsitekiApp).container
