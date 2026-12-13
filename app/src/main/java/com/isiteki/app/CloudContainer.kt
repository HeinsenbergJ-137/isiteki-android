package com.isiteki.app

import android.content.Context
import com.isiteki.app.data.backup.FileBackupRepository
import com.isiteki.app.data.mode.DataMode
import com.isiteki.app.data.remote.SupabaseAccount
import com.isiteki.app.data.remote.SupabaseAssistantLink
import com.isiteki.app.data.remote.SupabaseConfig
import com.isiteki.app.data.remote.SupabaseTaskStore
import com.isiteki.app.data.repository.RoomTaskSyncLocal
import com.isiteki.app.data.sync.BackgroundSync
import com.isiteki.app.domain.repository.AccountRepository
import com.isiteki.app.domain.repository.AssistantLinkRepository
import com.isiteki.app.domain.repository.BackupRepository
import com.isiteki.app.domain.usecase.SyncDriver
import com.isiteki.app.domain.usecase.SyncTasks

/**
 * Cuenta, sincronización, enlace del asistente y copia de los datos (D-044 a D-046) del contenedor
 * [c]. Separado de `AppContainer` por tamaño (ARCHITECTURE.md §6.3); se usa a través de sus propiedades.
 */
class CloudContainer(private val c: AppContainer, private val appContext: Context) {
    private val config by lazy { SupabaseConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) }

    /** Cuenta de Supabase (D-044): la misma sesión para los dos modos; solo sincronizan los datos reales. */
    val account: AccountRepository by lazy { SupabaseAccount(appContext, config, c.dateProvider) }

    /**
     * Sincronización de tareas (D-044). Solo trabaja mientras [c] es el contenedor del modo activo y
     * es el de los datos reales: al pasar al modo prueba (D-019), una pasada en vuelo deja de escribir.
     */
    val syncTasks: SyncTasks by lazy {
        SyncTasks(
            account,
            RoomTaskSyncLocal(c.database.profileDao(), c.database.taskDao(), c.tx, c.dateProvider),
            SupabaseTaskStore(config),
            c.dateProvider,
            activeEpoch = { if (c.mode == DataMode.REAL) (appContext as? IsitekiApp)?.epochOf(c) else null },
        )
    }

    /** Enlace secreto del asistente (D-045). */
    val assistantLink: AssistantLinkRepository by lazy { SupabaseAssistantLink(config, account) }

    /** Sincronización de fondo con WorkManager mientras hay sesión (D-044, O-013). */
    val backgroundSync: BackgroundSync by lazy { BackgroundSync(appContext) }

    /** Cuándo se sincroniza: en primer plano con cada cambio, y de fondo mientras hay sesión. */
    val syncDriver: SyncDriver by lazy {
        SyncDriver(sync = { c.loggedSync() }, scheduler = backgroundSync, reschedule = { c.rescheduleReminders() })
    }

    /** Copia de todos los datos reales (D-046): exportar y restaurar. */
    val backup: BackupRepository by lazy {
        FileBackupRepository(appContext, c.database, c.preferences, c.dateProvider, BuildConfig.VERSION_NAME)
    }
}
