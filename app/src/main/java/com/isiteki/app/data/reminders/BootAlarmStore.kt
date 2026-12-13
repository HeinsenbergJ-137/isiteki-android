package com.isiteki.app.data.reminders

import android.content.Context
import androidx.core.content.edit
import com.isiteki.app.domain.rules.BootAlarm
import com.isiteki.app.domain.rules.decodeBootAlarm
import com.isiteki.app.domain.rules.encodeBootAlarm

/**
 * Copias de las alarmas fuertes programadas (O-008) en el almacenamiento protegido del dispositivo: se
 * pueden leer antes del primer desbloqueo, al contrario que la base y los ajustes. Común a los dos modos
 * de datos, como los ids programados. No guarda nada más que lo que muestra la alarma.
 */
class BootAlarmStore(context: Context) {
    private val prefs = context.applicationContext.createDeviceProtectedStorageContext().getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun all(): List<BootAlarm> = prefs.all.values.mapNotNull { (it as? String)?.let(::decodeBootAlarm) }

    fun get(id: String): BootAlarm? = prefs.getString(id, null)?.let(::decodeBootAlarm)

    fun put(alarm: BootAlarm) = prefs.edit { putString(alarm.id, encodeBootAlarm(alarm)) }

    fun remove(id: String) = prefs.edit { remove(id) }

    fun clear() = prefs.edit { clear() }

    /** Deja solo las de [ids] (las alarmas que siguen programadas). */
    fun retain(ids: Set<String>) = prefs.edit { prefs.all.keys.filter { it !in ids }.forEach { key -> remove(key) } }

    private companion object {
        const val FILE = "isiteki_boot_alarms"
    }
}
