package com.isiteki.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.os.UserManagerCompat
import com.isiteki.app.data.reminders.LockedBootAlarms
import com.isiteki.app.data.reminders.ReminderIntents
import com.isiteki.app.data.time.RealClock
import com.isiteki.app.domain.rules.bootAlarmsToArm
import com.isiteki.app.domain.rules.isLockedDeliveryOnTime

/**
 * Alarmas fuertes antes del primer desbloqueo (O-008). Es `directBootAware`: recibe
 * `LOCKED_BOOT_COMPLETED` (vuelve a armar las alarmas guardadas en el almacenamiento protegido del
 * dispositivo) y esas alarmas al sonar. No toca el contenedor de la app: la base y los ajustes no se
 * pueden abrir hasta desbloquear.
 */
class LockedBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val locked = LockedBootAlarms(context, LockedBootReceiver::class.java)
        val realNow = RealClock.instant()
        when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> {
                // Ya desbloqueado: llega `BOOT_COMPLETED` y reprograma con los datos de verdad.
                if (UserManagerCompat.isUserUnlocked(context)) return
                locked.arm(bootAlarmsToArm(locked.store.all(), realNow))
            }
            LockedBootAlarms.ACTION_LOCKED_FIRE -> {
                val id = intent.getStringExtra(ReminderIntents.EXTRA_ID) ?: return
                val alarm = locked.store.get(id) ?: return
                if (UserManagerCompat.isUserUnlocked(context)) {
                    // Desbloqueado antes de sonar: la entrega normal comprueba si sigue vigente.
                    context.sendBroadcast(
                        ReminderIntents.broadcast(context, ReminderReceiver::class.java, ReminderIntents.ACTION_FIRE, alarm.id)
                            .putExtra(ReminderIntents.EXTRA_ID, alarm.id)
                            .putExtra(ReminderIntents.EXTRA_DATE, alarm.date.toString())
                            .putExtra(ReminderIntents.EXTRA_AT, alarm.at.toEpochMilliseconds())
                            .putExtra(ReminderIntents.EXTRA_MODE, alarm.mode),
                    )
                } else if (isLockedDeliveryOnTime(alarm, realNow)) {
                    locked.showLocked(alarm)
                }
            }
        }
    }
}
