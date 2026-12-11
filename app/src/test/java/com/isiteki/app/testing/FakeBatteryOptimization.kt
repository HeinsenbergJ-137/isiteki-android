package com.isiteki.app.testing

import com.isiteki.app.domain.repository.BatteryOptimization

/** Optimización de batería que el test enciende y apaga. */
class FakeBatteryOptimization(var active: Boolean = true) : BatteryOptimization {
    override fun isActive(): Boolean = active
}
