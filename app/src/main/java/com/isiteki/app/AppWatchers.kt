package com.isiteki.app

import android.util.Log
import com.isiteki.app.data.mode.DataMode
import com.isiteki.app.domain.rules.liveShownReminders
import com.isiteki.app.domain.usecase.SyncResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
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
 * hay sesión. Solo con los datos reales y si la compilación tiene proyecto de Supabase: si no (modo
 * prueba), quita la de fondo.
 */
fun AppContainer.startSync(): Job = appScope.launch {
    syncDriver.drive(syncEnabled, combine(accountRepository.observe(), taskRepository.observeTasks()) { account, _ -> account })
}

/** Una pasada en primer plano (al volver a la app); sin red, deja una de fondo para cuando vuelva. */
suspend fun AppContainer.syncNow() {
    if (syncEnabled) syncDriver.syncNow()
}

private val AppContainer.syncEnabled get() = mode == DataMode.REAL && accountRepository.isConfigured

/** Una pasada de `SyncTasks`; un error inesperado queda en el registro y cuenta como fallo. */
internal suspend fun AppContainer.loggedSync(): SyncResult = try {
    syncTasks.run()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("IsitekiSync", "No se pudo sincronizar", e)
    SyncResult.FAILED
}
