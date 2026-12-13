package com.isiteki.app.feature.onboarding

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.isiteki.app.ui.components.SystemWindow
import com.isiteki.app.ui.components.TimePickerDialog
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle

// ---- Paso 4 · Tus horarios ----

@Composable
internal fun ColumnScope.ScheduleStep(state: OnboardingUiState, vm: OnboardingViewModel) {
    val context = LocalContext.current
    var pickMorning by remember { mutableStateOf(false) }
    var pickEvening by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.setNotificationsGranted(notificationsGranted(context))
    }

    StepTitle("Tus horarios")
    SystemWindow(Modifier.fillMaxWidth(), label = "HORARIOS") {
        TimeRow("Revisión de la mañana", state.reviewTimeLabel, "Repasas ayer en 30 segundos.") { pickMorning = true }
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        TimeRow("Aviso de la noche", state.eveningTimeLabel, "Solo si aún no has cumplido nada.") { pickEvening = true }
    }
    if (state.notificationsGranted) {
        Text("✓ Avisos activados", style = monoStyle(13), color = IsitekiColors.White)
    } else {
        OutlineAction("ACTIVAR AVISOS") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openAppNotificationSettings(context)
            }
        }
    }
    if (isHonorOrHuawei()) {
        Text(
            "En HONOR, quita la optimización de batería o los avisos no llegarán.",
            style = MaterialTheme.typography.bodyMedium,
            color = IsitekiColors.Secondary,
        )
        OutlineAction("ABRIR AJUSTES") { openBatterySettings(context) }
    }

    if (pickMorning) TimePickerDialog(state.reviewTime, vm::setReviewTime) { pickMorning = false }
    if (pickEvening) TimePickerDialog(state.eveningTime, vm::setEveningTime) { pickEvening = false }
}

@Composable
private fun TimeRow(title: String, time: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = IsitekiColors.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = IsitekiColors.Muted)
        }
        Text(time, style = monoStyle(24), color = IsitekiColors.White)
    }
}

@Composable
private fun OutlineAction(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .border(BorderWidth, IsitekiColors.White)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = monoStyle(13), color = IsitekiColors.White)
    }
}

// ---- Plataforma: permiso de avisos y batería ----

internal fun notificationsGranted(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun isHonorOrHuawei(): Boolean =
    Build.MANUFACTURER.equals("HONOR", ignoreCase = true) || Build.MANUFACTURER.equals("HUAWEI", ignoreCase = true)

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
}

/**
 * Lista de optimización de batería del sistema, como Ajustes > Avisos (D-038, O-001). No pide la exención
 * directa (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, que Play restringe); si no se abre, la ficha de la app.
 */
private fun openBatterySettings(context: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
}

private fun openAppDetails(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
    } catch (_: android.content.ActivityNotFoundException) {
        // Sin pantalla de ajustes: no hay nada más que abrir.
    }
}
