package com.isiteki.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.isiteki.app.data.reminders.ReminderIntents
import com.isiteki.app.domain.rules.ReminderTarget
import com.isiteki.app.domain.rules.previousDay
import com.isiteki.app.navigation.IsitekiNavHost
import com.isiteki.app.navigation.Routes
import com.isiteki.app.ui.theme.IsitekiTheme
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

    override fun onResume() {
        super.onResume()
        // Al volver a primer plano, "hoy" se relee (medianoche, cambio de hora o de zona).
        (application as IsitekiApp).container.dateProvider.refresh()
    }

    /**
     * Ruta que pide una notificación de aviso, y la quita del intent para no abrirla otra vez. La
     * mañana abre la revisión de ayer o el plan de hoy; la noche y los hábitos, Hoy.
     */
    private fun takeRoute(intent: Intent): String? {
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
        }
    }
}
