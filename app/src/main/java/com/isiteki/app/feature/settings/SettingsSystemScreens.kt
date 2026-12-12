package com.isiteki.app.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri

// Pantallas del sistema que abre Ajustes > Avisos. Cada una prueba su pantalla y, si el sistema no la
// abre, la ficha de la app; devuelve false si no se abrió ninguna, para avisar en vez de cerrar la app.

/**
 * Ejecuta [attempts] en orden hasta que uno abra su pantalla. Un intento falla si no hay actividad
 * que lo atienda o si el sistema lo bloquea (`SecurityException`, Codex 2026-12-11).
 */
internal fun openFirstAvailable(vararg attempts: () -> Unit): Boolean = attempts.any { attempt ->
    try {
        attempt()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

/** «Alarmas y recordatorios» de la app (Android 12+; antes no hace falta permiso y la fila no sale). */
internal fun openExactAlarmSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    // Algunos fabricantes no tienen esa pantalla: la ficha de la app lleva al mismo permiso.
    return openFirstAvailable(
        { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri(context))) },
        { openAppDetails(context) },
    )
}

/**
 * Lista de optimización de batería del sistema (D-038). No pide la exención directa
 * (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, que Play restringe); si no se puede abrir, la ficha de la app.
 */
internal fun openBatteryOptimizationSettings(context: Context): Boolean = openFirstAvailable(
    { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
    { openAppDetails(context) },
)

/** «Notificaciones a pantalla completa» de la app (Android 14+, D-042); si no se puede abrir, la ficha de la app. */
internal fun openFullScreenSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
    return openFirstAvailable(
        { context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context))) },
        { openAppDetails(context) },
    )
}

private fun openAppDetails(context: Context) =
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context)))

private fun packageUri(context: Context) = "package:${context.packageName}".toUri()
