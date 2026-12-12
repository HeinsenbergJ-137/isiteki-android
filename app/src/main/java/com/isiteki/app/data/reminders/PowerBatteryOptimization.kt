package com.isiteki.app.data.reminders

import android.content.Context
import android.os.PowerManager
import com.isiteki.app.domain.repository.BatteryOptimization

/** Optimización de batería leída de `PowerManager` (D-038). Sin servicio de energía, se da por inactiva. */
class PowerBatteryOptimization(context: Context) : BatteryOptimization {
    private val appContext = context.applicationContext

    override fun isActive(): Boolean {
        val power = appContext.getSystemService(PowerManager::class.java) ?: return false
        return !power.isIgnoringBatteryOptimizations(appContext.packageName)
    }
}
