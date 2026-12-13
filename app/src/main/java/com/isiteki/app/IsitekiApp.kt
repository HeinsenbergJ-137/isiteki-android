package com.isiteki.app

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.core.os.UserManagerCompat
import com.isiteki.app.data.backup.PendingRestore
import com.isiteki.app.data.mode.DataMode
import com.isiteki.app.data.mode.DataModeStore
import com.isiteki.app.data.sync.BackgroundSync
import com.isiteki.app.reminders.ReminderReceiver
import kotlinx.coroutines.Job

class IsitekiApp : Application() {
    /**
     * Un contenedor por modo de datos (D-019), creado la primera vez que se usa y nunca cerrado: así
     * cada archivo de base tiene una sola instancia de Room y cambiar de modo no corta consultas en
     * marcha de la pantalla que se cierra.
     */
    private val containers = mutableMapOf<DataMode, AppContainer>()

    private lateinit var active: AppContainer

    /**
     * Contenedor del modo activo. Se crea la primera vez que se pide: el proceso puede arrancar antes
     * del primer desbloqueo (alarmas fuertes, O-008), cuando el modo de datos y la base aún no se pueden
     * leer; ningún componente de ese momento lo pide.
     */
    val container: AppContainer
        get() {
            ensureSelected()
            return active
        }

    /** Sube cada vez que se elige un modo: real → prueba → real son dos épocas distintas del mismo contenedor. */
    @Volatile private var epoch = 0L

    /** La época actual si [candidate] es el contenedor del modo activo (D-019); si no, `null`. */
    fun epochOf(candidate: AppContainer): Long? = if (::active.isInitialized && active === candidate) epoch else null

    /** Vigilancia de los avisos (D-029) del contenedor activo; la del otro modo se cancela al cambiar. */
    private var reminders: Job? = null

    /** Vigilancia de los hitos (D-034) del contenedor activo. */
    private var milestones: Job? = null
    private var sync: Job? = null

    override fun onCreate() {
        super.onCreate()
        // El proceso de reinicio (D-046) solo cierra y abre la app: ni bases ni avisos.
        if (RestartActivity.isRestartProcess(this)) return
        // Bloqueado tras reiniciar (O-008): solo corre `LockedBootReceiver`; el resto espera al desbloqueo.
        if (!UserManagerCompat.isUserUnlocked(this)) return
        ensureSelected()
    }

    /** Primer arranque con el móvil desbloqueado: aquí o, si el proceso nació bloqueado, al pedir el contenedor. */
    @Synchronized
    private fun ensureSelected() {
        if (::active.isInitialized) return
        // Una copia confirmada sustituye a la base real antes de que nadie la abra (D-046).
        PendingRestore.applyIfReady(this)
        // La alarma horaria de sincronización de la Fase 11 se sustituyó por WorkManager (O-013).
        BackgroundSync.cancelLegacyAlarm(this, ReminderReceiver::class.java)
        select(DataModeStore.read(this))
    }

    /** Cierra el proceso y vuelve a abrir la app, que arranca con la copia restaurada (D-046). */
    fun restartProcess(activity: Activity) = RestartActivity.restart(activity)

    /**
     * Cambia los datos de la app (modo prueba o datos reales, D-019) y vuelve a abrir la interfaz desde
     * cero, para que ninguna pantalla siga leyendo la base anterior.
     */
    fun switchData(activity: Activity, mode: DataMode) {
        DataModeStore.write(this, mode)
        select(mode)
        restartUi(activity)
    }

    /** Enciende o apaga el modo prueba (solo debug; en release no hay forma de llegar aquí). */
    fun setTestMode(activity: Activity, enabled: Boolean) = switchData(activity, if (enabled) DataMode.TEST else DataMode.REAL)

    /** Vuelve a abrir la interfaz desde cero (tras cargar un escenario o reiniciar los datos). */
    fun restartUi(activity: Activity) {
        activity.startActivity(
            Intent(activity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        activity.finish()
    }

    /**
     * Activa el contenedor de [mode] y sus avisos: los del otro modo dejan de vigilarse y la primera
     * reprogramación cancela sus alarmas (los ids programados son comunes a los dos modos, D-019).
     */
    @Synchronized
    private fun select(mode: DataMode) {
        epoch++
        active = containers.getOrPut(mode) {
            AppContainer(this, mode).also { created -> Features.forEach { it.onAppStart(created) } }
        }
        reminders?.cancel()
        reminders = active.startReminders()
        milestones?.cancel()
        milestones = active.startMilestones()
        sync?.cancel()
        sync = active.startSync()
    }
}
