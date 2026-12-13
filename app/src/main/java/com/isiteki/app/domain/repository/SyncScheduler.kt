package com.isiteki.app.domain.repository

/** Sincronización de fondo de las tareas (D-044, O-013). La implementación con WorkManager vive en `data/sync`. */
interface SyncScheduler {
    /** Programa la pasada periódica (no la reinicia si ya estaba). */
    fun schedule()

    /** Pide una pasada en cuanto haya red; una petición durante una pasada en marcha no se pierde. */
    suspend fun syncSoon()

    /** Quita la periódica y la pendiente (sin sesión o fuera de los datos reales). */
    fun cancel()
}
