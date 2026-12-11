package com.isiteki.app.domain.repository

// Contrato de la optimización de batería del sistema (D-038). La implementación con PowerManager vive
// en `data/reminders`; Ajustes > Avisos la usa para decir que los avisos pueden llegar tarde.

interface BatteryOptimization {
    /**
     * Si el sistema optimiza la batería de la app (no está en su lista de exentas): las capas de
     * algunos fabricantes, como HONOR, cierran la app en segundo plano y retrasan sus alarmas.
     */
    fun isActive(): Boolean
}
