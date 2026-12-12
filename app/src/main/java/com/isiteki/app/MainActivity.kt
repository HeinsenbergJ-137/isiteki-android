package com.isiteki.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.isiteki.app.data.focus.FocusIntents
import com.isiteki.app.data.reminders.ReminderIntents
import com.isiteki.app.domain.rules.FocusCheck
import com.isiteki.app.domain.rules.ReminderTarget
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.navigation.IsitekiNavHost
import com.isiteki.app.navigation.Routes
import com.isiteki.app.ui.theme.IsitekiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

class MainActivity : ComponentActivity() {
    /** Pantalla que pide abrir una notificación de aviso (D-029), hasta que la navegación la abre. */
    private val openRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Barras del sistema negras con iconos claros.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
        )
        super.onCreate(savedInstanceState)
        // Al recrearse (rotación), la navegación ya está donde la dejó el aviso.
        if (savedInstanceState == null) openRoute.value = takeRoute(intent)
        setContent {
            IsitekiTheme {
                IsitekiNavHost(openRoute = openRoute.value, onRouteOpened = { openRoute.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRoute.value = takeRoute(intent)
    }

    override fun onStart() {
        super.onStart()
        // Al abrir la app, la notificación del enfoque vuelve si se quitó deslizándola (D-032).
        val c = (application as IsitekiApp).container
        c.appScope.launch {
            try {
                c.focusSync.republish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo publicar el enfoque", e)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Al volver a primer plano, "hoy" se relee (medianoche, cambio de hora o de zona).
        (application as IsitekiApp).container.dateProvider.refresh()
        // Al abrir la app se baja lo que llegó de la nube (D-044): lo que creó un asistente, por ejemplo.
        val container = (application as IsitekiApp).container
        container.appScope.launch { runCatching { container.syncTasks.run() } }
    }

    /**
     * Ruta que pide una notificación de aviso, y la quita del intent para no abrirla otra vez. La
     * mañana abre la revisión de ayer o el plan de hoy; la noche y los hábitos, Hoy. Las del enfoque
     * abren su pantalla ([takeFocusRoute]).
     */
    private fun takeRoute(intent: Intent): String? {
        takeFocusRoute(intent)?.let { return it }
        val target = intent.getStringExtra(ReminderIntents.EXTRA_OPEN)?.let { name ->
            ReminderTarget.entries.firstOrNull { it.name == name }
        }
        val date = intent.getStringExtra(ReminderIntents.EXTRA_OPEN_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        intent.removeExtra(ReminderIntents.EXTRA_OPEN)
        intent.removeExtra(ReminderIntents.EXTRA_OPEN_DATE)
        if (target == null || date == null) return null
        return when (target) {
            ReminderTarget.TODAY -> Routes.TODAY
            ReminderTarget.REVIEW -> Routes.review(date.previousDay())
            ReminderTarget.PLAN -> Routes.plan(date)
            ReminderTarget.TASKS -> Routes.TASKS
        }
    }

    /**
     * Pantalla que pide una notificación del enfoque (D-032): la pantalla de enfoque, con la hoja de
     * `TERMINAR`, o `EMPEZAR` del aviso de un hábito, que empieza la sesión antes de abrirla.
     */
    private fun takeFocusRoute(intent: Intent): String? {
        val open = intent.getStringExtra(FocusIntents.EXTRA_OPEN) ?: return null
        intent.removeExtra(FocusIntents.EXTRA_OPEN)
        return when (open) {
            FocusIntents.OPEN -> Routes.FOCUS
            FocusIntents.FINISH -> Routes.FOCUS_FINISH
            FocusIntents.START -> {
                startFocus(intent)
                null
            }
            else -> null
        }
    }

    /** `EMPEZAR`: empieza el enfoque (mismas comprobaciones que «Solo hoy») y abre la sesión en curso. */
    private fun startFocus(intent: Intent) {
        val c = (application as IsitekiApp).container
        val habitId = intent.getStringExtra(FocusIntents.EXTRA_HABIT) ?: return
        val date = intent.getStringExtra(FocusIntents.EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        intent.getStringExtra(FocusIntents.EXTRA_REMINDER)?.let(c.reminderNotifier::cancel)
        lifecycleScope.launch {
            val check = try {
                c.startFocus.start(habitId, date)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo empezar el enfoque", e)
                null
            }
            openRoute.value = if (check == FocusCheck.OK || check == FocusCheck.BUSY) Routes.FOCUS else Routes.TODAY
        }
    }

    private companion object {
        const val TAG = "IsitekiFocus"
    }
}
