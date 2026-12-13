package com.isiteki.app

import android.util.Log
import com.isiteki.app.data.mode.DataMode
import com.isiteki.app.data.sync.shouldRetrySync
import com.isiteki.app.domain.rules.liveShownReminders
import com.isiteki.app.domain.usecase.SyncResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

// Vigilantes del modo activo: trabajos que viven en `appScope` y que `IsitekiApp` arranca para el
// contenedor del modo activo y cancela para el otro al cambiar (D-019).

/**
 * Reprograma los avisos ahora y cada vez que cambian hábitos, planes, registros, revisiones,
 * ajustes o el día. Solo un contenedor (el del modo activo) los vigila: `IsitekiApp` cancela el
 * del otro modo al cambiar.
 */
fun AppContainer.startReminders(): Job = appScope.launch {
    reminderNotifier.ensureChannels()
    rescheduleReminders.inputs().collectLatest { input ->
        try {
            rescheduleReminders.apply(input)
            // Un aviso ya visible deja de valer si su hábito o su tarea cambiaron (D-041, D-042): se retira.
            val live = liveShownReminders(reminderNotifier.shownTimedIds(), rescheduleReminders.zone(), input)
            reminderNotifier.retireStale(live.mapValues { it.value.toString() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("IsitekiReminders", "No se pudieron programar los avisos", e)
        }
    }
}

/**
 * Evalúa los hitos al abrir la app y con cada cambio del progreso (D-034): siembra un perfil nuevo y
 * recoge lo que no llega por una escritura (un día nuevo con registros futuros). Los registros y la
 * revisión ya los evalúan en su transacción. Como los avisos, solo lo vigila el contenedor del modo activo.
 */
fun AppContainer.startMilestones(): Job = appScope.launch {
    checkMilestones.inputs().collectLatest {
        try {
            checkMilestones.check()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("IsitekiMilestones", "No se pudieron comprobar los hitos", e)
        }
    }
}

/**
 * Sincroniza las tareas con la nube (D-044) al entrar y cada vez que cambian, con una pausa de 2 s
 * para juntar escrituras seguidas, y programa la sincronización de fondo (WorkManager, O-013) mientras
 * hay sesión. Solo con los datos reales y si la compilación tiene proyecto de Supabase.
 *
 * Una pasada nunca se cancela a medias por un cambio nuevo (sus propias escrituras cambian la tabla):
 * los cambios que llegan mientras sincroniza se juntan en una sola pasada después (`conflate`).
 */
fun AppContainer.startSync(): Job = appScope.launch {
    if (mode != DataMode.REAL || !accountRepository.isConfigured) return@launch
    combine(accountRepository.observe(), taskRepository.observeTasks()) { account, _ -> account }.conflate().collect { account ->
        if (account == null) {
            backgroundSync.cancel()
            return@collect
        }
        backgroundSync.schedule()
        delay(SYNC_DEBOUNCE_MS)
        syncNow()
    }
}

/**
 * Una pasada en primer plano (al abrir la app o tras un cambio). Si no pudo terminar (sin red o con la
 * nube fallando), deja a WorkManager una pasada para cuando vuelva la red, que no depende de que la
 * app siga abierta (O-013).
 */
suspend fun AppContainer.syncNow() {
    if (mode != DataMode.REAL || !accountRepository.isConfigured) return
    val result = try {
        syncTasks.run()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("IsitekiSync", "No se pudo sincronizar", e)
        SyncResult.FAILED
    }
    if (shouldRetrySync(result, attempt = 0)) backgroundSync.syncSoon()
}

private const val SYNC_DEBOUNCE_MS = 2_000L
