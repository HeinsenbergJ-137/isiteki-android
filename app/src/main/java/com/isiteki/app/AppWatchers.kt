package com.isiteki.app

import android.util.Log
import com.isiteki.app.domain.rules.liveShownReminders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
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
