package com.isiteki.app

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.isiteki.app.data.backup.FileBackupRepository
import com.isiteki.app.data.focus.AlarmFocusEndAlarm
import com.isiteki.app.data.focus.DataStoreFocusRepository
import com.isiteki.app.data.focus.SystemFocusPoster
import com.isiteki.app.data.local.IsitekiDatabase
import com.isiteki.app.data.local.RoomTransactionRunner
import com.isiteki.app.data.local.TransactionRunner
import com.isiteki.app.data.mode.DataMode
import com.isiteki.app.data.preferences.PreferencesStore
import com.isiteki.app.data.preferences.isitekiDataStore
import com.isiteki.app.data.preferences.isitekiTestDataStore
import com.isiteki.app.data.reminders.AlarmReminderScheduler
import com.isiteki.app.data.reminders.PowerBatteryOptimization
import com.isiteki.app.data.reminders.ReminderNotifier
import com.isiteki.app.data.remote.SupabaseAccount
import com.isiteki.app.data.remote.SupabaseAssistantLink
import com.isiteki.app.data.remote.SupabaseConfig
import com.isiteki.app.data.remote.SupabaseTaskStore
import com.isiteki.app.data.repository.MilestoneLedger
import com.isiteki.app.data.repository.RoomDayNoteRepository
import com.isiteki.app.data.repository.RoomDayPlanRepository
import com.isiteki.app.data.repository.RoomHabitLogRepository
import com.isiteki.app.data.repository.RoomHabitRepository
import com.isiteki.app.data.repository.RoomJournalRepository
import com.isiteki.app.data.repository.RoomLifeMarkRepository
import com.isiteki.app.data.repository.RoomMilestoneRepository
import com.isiteki.app.data.repository.RoomMonthPlanRepository
import com.isiteki.app.data.repository.RoomMorningReviewRepository
import com.isiteki.app.data.repository.RoomProfileRepository
import com.isiteki.app.data.repository.RoomTaskRepository
import com.isiteki.app.data.repository.RoomTaskSyncLocal
import com.isiteki.app.data.sound.SoundPoolPlayer
import com.isiteki.app.data.sync.BackgroundSync
import com.isiteki.app.data.time.SystemDateProvider
import com.isiteki.app.debugtools.createDebugTools
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AssistantLinkRepository
import com.isiteki.app.domain.repository.BackupRepository
import com.isiteki.app.domain.repository.BatteryOptimization
import com.isiteki.app.domain.repository.DayNoteRepository
import com.isiteki.app.domain.repository.DayPlanRepository
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.FocusRepository
import com.isiteki.app.domain.repository.HabitLogRepository
import com.isiteki.app.domain.repository.HabitRepository
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LifeMarkRepository
import com.isiteki.app.domain.repository.MilestoneRepository
import com.isiteki.app.domain.repository.MonthPlanRepository
import com.isiteki.app.domain.repository.MorningReviewRepository
import com.isiteki.app.domain.repository.OnboardingDraftStore
import com.isiteki.app.domain.repository.ProfileRepository
import com.isiteki.app.domain.repository.ReminderScheduler
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.repository.SoundPlayer
import com.isiteki.app.domain.repository.TaskRepository
import com.isiteki.app.domain.usecase.CheckMilestones
import com.isiteki.app.domain.usecase.FocusSync
import com.isiteki.app.domain.usecase.ReminderActions
import com.isiteki.app.domain.usecase.RescheduleReminders
import com.isiteki.app.domain.usecase.StartFocus
import com.isiteki.app.domain.usecase.SyncDriver
import com.isiteki.app.domain.usecase.SyncTasks
import com.isiteki.app.domain.usecase.TaskDoneCue
import com.isiteki.app.reminders.AlarmActivity
import com.isiteki.app.reminders.FocusReceiver
import com.isiteki.app.reminders.ReminderReceiver
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone

/**
 * Contenedor de dependencias manual (sin Hilt ni Koin). Todo se crea de forma perezosa.
 * Los ViewModels solo ven las interfaces de `domain.repository`.
 */
class AppContainer(context: Context, val mode: DataMode = DataMode.REAL) {
    private val appContext = context.applicationContext

    /** Ámbito de la app: vive tanto como el proceso (hay como mucho un contenedor por modo). */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Base del modo activo: la real o la de prueba (D-019), nunca las dos. */
    val database: IsitekiDatabase by lazy { IsitekiDatabase.build(appContext, mode.databaseName) }
    private val settingsDataStore by lazy { if (mode == DataMode.TEST) appContext.isitekiTestDataStore else appContext.isitekiDataStore }
    val preferences: PreferencesStore by lazy { PreferencesStore(settingsDataStore) }

    /** Sesión de enfoque (D-032): en el mismo DataStore que los ajustes del modo activo. */
    val focusStore: DataStoreFocusRepository by lazy { DataStoreFocusRepository(settingsDataStore) }
    val focusRepository: FocusRepository get() = focusStore

    /**
     * Notificación fijada y alarma de fin del enfoque (D-032), con los datos de este modo (D-019): la
     * sesión vive en el reloj real y la fecha simulada solo da el día del registro.
     */
    val focusSync: FocusSync by lazy {
        FocusSync(
            focusRepository,
            journalRepository,
            habitLogRepository,
            SystemFocusPoster(appContext, FocusReceiver::class.java, mode.name),
            AlarmFocusEndAlarm(appContext, FocusReceiver::class.java, mode.name),
            dateProvider,
            zone = { TimeZone.currentSystemDefault() },
            mode = mode.name,
        )
    }

    /** Empieza enfoques desde «Solo hoy» y desde `EMPEZAR` del aviso de un hábito. */
    val startFocus: StartFocus by lazy {
        StartFocus(journalRepository, dayPlanRepository, focusRepository, habitLogRepository, focusSync, dateProvider)
    }

    /** Ajustes locales (modo duro, pistas vistas): la misma instancia de DataStore que [preferences]. */
    val settingsRepository: SettingsRepository get() = preferences

    /** Borrador del onboarding, en el mismo DataStore: el modo prueba tiene el suyo (D-019). */
    val onboardingDraftStore: OnboardingDraftStore get() = preferences

    val dateProvider: SystemDateProvider by lazy {
        if (mode == DataMode.TEST) {
            // Se lee una vez al crear el contenedor, para que «hoy» nunca se vea sin simular.
            val offset = runBlocking { preferences.simulatedOffsetDays.first() }
            SystemDateProvider(appScope, allowOffset = true, initialOffsetDays = offset)
        } else {
            SystemDateProvider(appScope)
        }
    }

    /** Herramientas de DEPURACIÓN: solo en la compilación debug, `null` en release. */
    val debugTools: DebugTools? by lazy { createDebugTools(this, appContext) }
    private val tx: TransactionRunner by lazy { RoomTransactionRunner(database) }

    val profileRepository: ProfileRepository by lazy {
        RoomProfileRepository(
            database.profileDao(),
            database.habitDao(),
            database.habitScheduleDao(),
            database.futureSelfDao(),
            tx,
            dateProvider,
        )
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

    /** Hitos calculados dentro de cada transacción de progreso (D-034). */
    private val milestoneLedger: MilestoneLedger by lazy {
        with(database) {
            MilestoneLedger(profileDao(), habitDao(), habitScheduleDao(), habitLogDao(), morningReviewDao(), milestoneDao(), dateProvider)
        }
    }

    val habitLogRepository: HabitLogRepository by lazy {
        RoomHabitLogRepository(
            database.profileDao(),
            database.habitDao(),
            database.habitScheduleDao(),
            database.habitLogDao(),
            database.morningReviewDao(),
            database.habitDayPlanDao(),
            tx,
            dateProvider,
            milestoneLedger,
        )
    }

    val dayPlanRepository: DayPlanRepository by lazy {
        RoomDayPlanRepository(
            database.profileDao(),
            database.habitDao(),
            database.habitScheduleDao(),
            database.habitLogDao(),
            database.morningReviewDao(),
            database.habitDayPlanDao(),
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
            database.dayNoteDao(),
        )
    }

    val morningReviewRepository: MorningReviewRepository by lazy {
        RoomMorningReviewRepository(
            database.profileDao(),
            database.habitDao(),
            database.habitScheduleDao(),
            database.habitLogDao(),
            database.morningReviewDao(),
            database.habitDayPlanDao(),
            database.dayNoteDao(),
            tx,
            dateProvider,
            milestoneLedger,
        )
    }

    /** Plan del mes y «Prepara el mes» (D-031). */
    val monthPlanRepository: MonthPlanRepository by lazy {
        RoomMonthPlanRepository(
            database.profileDao(),
            database.habitDao(),
            database.habitScheduleDao(),
            database.morningReviewDao(),
            database.monthPlanDao(),
            tx,
            dateProvider,
        )
    }

    /** «Lo mejor del día» (D-031). */
    val dayNoteRepository: DayNoteRepository by lazy {
        RoomDayNoteRepository(database.profileDao(), database.morningReviewDao(), database.dayNoteDao(), tx, dateProvider)
    }

    /** Fechas marcadas en VIDA (D-039). */
    val lifeMarkRepository: LifeMarkRepository by lazy {
        RoomLifeMarkRepository(database.profileDao(), database.lifeMarkDao(), tx, dateProvider)
    }

    /** Tareas sueltas e inbox (D-041). */
    val taskRepository: TaskRepository by lazy { RoomTaskRepository(database.profileDao(), database.taskDao(), tx, dateProvider) }

    /** Modo prueba activo (D-019): las features lo consultan sin importar `data`. */
    val isTestMode: Boolean get() = mode == DataMode.TEST

    /** Cuenta de Supabase (D-044): la misma sesión para los dos modos; solo sincronizan los datos reales. */
    val accountRepository: AccountRepository by lazy {
        SupabaseAccount(appContext, SupabaseConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY), dateProvider)
    }

    /**
     * Sincronización de tareas (D-044). Solo trabaja mientras este contenedor es el del modo activo y
     * es el de los datos reales: al pasar al modo prueba (D-019), una pasada en vuelo deja de escribir.
     */
    val syncTasks: SyncTasks by lazy {
        SyncTasks(
            accountRepository,
            RoomTaskSyncLocal(database.profileDao(), database.taskDao(), tx, dateProvider),
            SupabaseTaskStore(SupabaseConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY)),
            dateProvider,
            activeEpoch = { if (mode == DataMode.REAL) (appContext as? IsitekiApp)?.epochOf(this) else null },
        )
    }

    /** Enlace secreto del asistente (D-045). */
    val assistantLink: AssistantLinkRepository by lazy {
        SupabaseAssistantLink(SupabaseConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY), accountRepository)
    }

    /** Sincronización de fondo con WorkManager mientras hay sesión (D-044, O-013). */
    val backgroundSync: BackgroundSync by lazy { BackgroundSync(appContext) }

    /** Cuándo se sincroniza: en primer plano con cada cambio, y de fondo mientras hay sesión. */
    val syncDriver: SyncDriver by lazy {
        SyncDriver(sync = { loggedSync() }, scheduler = backgroundSync, reschedule = { rescheduleReminders() })
    }

    /** Copia de todos los datos reales (D-046): exportar y restaurar. */
    val backupRepository: BackupRepository by lazy {
        FileBackupRepository(appContext, database, preferences, accountRepository, dateProvider, BuildConfig.VERSION_NAME)
    }

    /** Hitos de la celebración grande (D-034). */
    val milestoneRepository: MilestoneRepository by lazy { RoomMilestoneRepository(database.milestoneDao(), milestoneLedger, tx) }

    /** Comprueba y guarda hitos; la cola de celebraciones pendientes para la pantalla. */
    val checkMilestones: CheckMilestones by lazy { CheckMilestones(journalRepository, milestoneRepository) }

    /** Sonidos de las celebraciones (D-030). */
    val soundPlayer: SoundPlayer by lazy { SoundPoolPlayer(appContext) }

    val taskDoneCue: TaskDoneCue by lazy { TaskDoneCue(settingsRepository, soundPlayer) }

    // ---- Avisos (D-029) ----

    /** Alarmas de AlarmManager: comunes a los dos modos (los ids programados se guardan aparte). */
    val reminderScheduler: ReminderScheduler by lazy { AlarmReminderScheduler(appContext, ReminderReceiver::class.java, mode.name) }

    val reminderNotifier: ReminderNotifier by lazy {
        ReminderNotifier(appContext, ReminderReceiver::class.java, AlarmActivity::class.java, mode.name)
    }

    /** Optimización de batería del sistema, para la línea de Ajustes > Avisos (D-038). */
    val batteryOptimization: BatteryOptimization by lazy { PowerBatteryOptimization(appContext) }

    /** Calcula y programa los avisos con los datos y la fecha (simulada o no) de este modo. */
    val rescheduleReminders: RescheduleReminders by lazy {
        RescheduleReminders(
            journalRepository,
            dayPlanRepository,
            taskRepository,
            settingsRepository,
            dateProvider,
            reminderScheduler,
            zone = { TimeZone.currentSystemDefault() },
            offsetDays = { dateProvider.simulatedOffsetDays },
            realNow = { Instant.fromEpochMilliseconds(dateProvider.realNowMillis()) },
            mode = mode.name,
        )
    }

    val reminderActions: ReminderActions by lazy {
        ReminderActions(dayPlanRepository, habitLogRepository, taskRepository, rescheduleReminders) { TimeZone.currentSystemDefault() }
    }
}

/** Contenedor de la app desde una fábrica de ViewModels (`initializer { container() }`). */
fun CreationExtras.container(): AppContainer = (this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as IsitekiApp).container
