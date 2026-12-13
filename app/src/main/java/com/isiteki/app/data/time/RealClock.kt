package com.isiteki.app.data.time

import kotlin.time.Instant

/**
 * El reloj real del dispositivo sin contenedor (O-008): para lo que corre antes del primer desbloqueo,
 * cuando no se puede crear `SystemDateProvider` (su modo de datos se lee de los ajustes cifrados).
 */
object RealClock {
    fun instant(): Instant = Instant.fromEpochMilliseconds(System.currentTimeMillis())
}
