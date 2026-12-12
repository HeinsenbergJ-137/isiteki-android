package com.isiteki.app.reminders

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.isiteki.app.IsitekiApp
import com.isiteki.app.data.reminders.ReminderIntents
import com.isiteki.app.domain.rules.ALARM_LABEL
import com.isiteki.app.ui.components.LinkLabel
import com.isiteki.app.ui.components.PrimaryButton
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.IsitekiTheme
import com.isiteki.app.ui.theme.Spacing
import com.isiteki.app.ui.theme.monoStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pantalla completa de una alarma (D-042): aparece sobre el bloqueo mientras suena. El sonido es el de
 * la notificación; los botones mandan las mismas órdenes que los suyos (`HECHO`, `+10 MIN`), que el
 * receptor revalida, y `APAGAR` la quita. Excepción registrada a «nada de popups» (D-041).
 */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // `showWhenLocked` y `turnScreenOn` del manifiesto valen desde API 27; en la 26, con flags.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        // Mientras está abierta: si la alarma se atendió desde la bandeja o se retiró, se cierra.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    if (!stillRinging()) finish()
                    delay(CHECK_MS)
                }
            }
        }
        render(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render(intent)
    }

    private fun stillRinging(): Boolean {
        val id = intent.getStringExtra(ReminderIntents.EXTRA_ID) ?: return false
        return (application as IsitekiApp).container.reminderNotifier.isAlarmShown(id)
    }

    private fun render(intent: Intent) {
        val id = intent.getStringExtra(ReminderIntents.EXTRA_ID) ?: return finish()
        val title = intent.getStringExtra(ReminderIntents.EXTRA_TITLE).orEmpty()
        val text = intent.getStringExtra(ReminderIntents.EXTRA_TEXT)
        val canSnooze = intent.getBooleanExtra(ReminderIntents.EXTRA_CAN_SNOOZE, false)
        setContent {
            IsitekiTheme {
                AlarmContent(
                    title = title,
                    text = text,
                    canSnooze = canSnooze,
                    onDone = { send(intent, ReminderIntents.ACTION_DONE, id) },
                    onSnooze = { send(intent, ReminderIntents.ACTION_SNOOZE, id) },
                    onOff = {
                        (application as IsitekiApp).container.reminderNotifier.cancel(id)
                        finish()
                    },
                )
            }
        }
    }

    /** La misma orden que el botón de la notificación, con los mismos datos del aviso. */
    private fun send(source: Intent, action: String, id: String) {
        val order = ReminderIntents.broadcast(this, ReminderReceiver::class.java, action, id)
        listOf(
            ReminderIntents.EXTRA_ID,
            ReminderIntents.EXTRA_DATE,
            ReminderIntents.EXTRA_HABIT,
            ReminderIntents.EXTRA_TASK,
            ReminderIntents.EXTRA_TIME,
            ReminderIntents.EXTRA_TITLE,
            ReminderIntents.EXTRA_MODE,
        ).forEach { key -> source.getStringExtra(key)?.let { order.putExtra(key, it) } }
        sendBroadcast(order)
        finish()
    }
}

private const val CHECK_MS = 1_000L

@Composable
private fun AlarmContent(
    title: String,
    text: String?,
    canSnooze: Boolean,
    onDone: () -> Unit,
    onSnooze: () -> Unit,
    onOff: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(IsitekiColors.Black).padding(Spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(ALARM_LABEL, style = monoStyle(12), color = IsitekiColors.Muted)
        Spacer(Modifier.height(Spacing.l))
        Text(title, style = MaterialTheme.typography.headlineMedium, color = IsitekiColors.White)
        text?.let {
            Spacer(Modifier.height(Spacing.s))
            Text(it, style = monoStyle(14), color = IsitekiColors.Secondary)
        }
        Spacer(Modifier.height(Spacing.xl))
        PrimaryButton("HECHO", onClick = onDone, modifier = Modifier.fillMaxWidth())
        if (canSnooze) {
            Spacer(Modifier.height(Spacing.m))
            PrimaryButton("+10 MIN", onClick = onSnooze, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(Spacing.m))
        LinkLabel("APAGAR", onOff)
    }
}
