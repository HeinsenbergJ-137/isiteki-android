package com.isiteki.app.navigation

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.isiteki.app.AppContainer

/**
 * Contrato de una feature (docs/ARCHITECTURE.md §4.1). Cada `feature/<x>/XFeature.kt` expone un
 * objeto que lo implementa y se registra en `Features.kt`; la app solo conoce esa lista.
 */
interface Feature {
    /** Pestaña de la barra inferior, o null si no tiene. */
    val tab: Tab? get() = null

    /** Registra sus destinos. Vacío si la feature no tiene pantalla. */
    fun register(graph: NavGraphBuilder, nav: Navigator) {}

    /** Arranque sin pantalla (p. ej. programar un recordatorio). Se llama en IsitekiApp.onCreate. */
    fun onAppStart(container: AppContainer) {}

    /**
     * Capa a pantalla completa por encima de cualquier pantalla (p. ej. la celebración grande, D-034),
     * o `null` si no tiene. La pinta la cáscara de la app, encima de la navegación.
     */
    val overlay: (@Composable () -> Unit)? get() = null
}

/** Pestaña de la barra inferior. El orden de `Features` es el orden de las pestañas. */
data class Tab(val route: String, val label: String, @DrawableRes val icon: Int)

/** Navegación que se ofrece a las features: se enlazan por rutas ([Routes]), nunca por imports. */
class Navigator(private val controller: NavHostController) {
    /** Abre [route] encima de la actual, sin duplicarla si ya está arriba. */
    fun open(route: String) = controller.navigate(route) { launchSingleTop = true }

    /**
     * Vuelve a [route] cerrando lo que haya encima. Si no está en la pila (p. ej. una pantalla abierta
     * desde una notificación), la abre como única pantalla.
     */
    fun backTo(route: String) {
        if (!controller.popBackStack(route, inclusive = false)) openAlone(route)
    }

    /**
     * Vuelve a [route] dejándole [result] en su `savedStateHandle` con la clave [key] (p. ej. el
     * aviso `Día planificado.` para Hoy). Si [route] no está en la pila, la abre con [result].
     */
    fun backTo(route: String, key: String, result: String) {
        controller.previousBackStackEntry?.takeIf { it.destination.route == route }?.savedStateHandle?.set(key, result)
        if (!controller.popBackStack(route, inclusive = false)) {
            openAlone(route)
            controller.currentBackStackEntry?.savedStateHandle?.set(key, result)
        }
    }

    /** Abre [route] vaciando la pila. */
    private fun openAlone(route: String) = controller.navigate(route) {
        popUpTo(controller.graph.id) { inclusive = true }
        launchSingleTop = true
    }

    /**
     * Abre la pestaña de [route] como si se tocara en la barra inferior, quitando lo que haya
     * encima de Hoy (p. ej. Ajustes → Mes). [route] puede llevar argumentos.
     */
    fun openTab(route: String) = controller.navigate(route) {
        popUpTo(Routes.TODAY) { saveState = true }
        launchSingleTop = true
    }

    /** Va a [to] sacando [from] de la pila (p. ej. onboarding → Hoy). */
    fun replace(from: String, to: String) = controller.navigate(to) { popUpTo(from) { inclusive = true } }
}
