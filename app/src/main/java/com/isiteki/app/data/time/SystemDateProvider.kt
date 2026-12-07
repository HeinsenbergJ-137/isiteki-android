package com.isiteki.app.data.time

import com.isiteki.app.domain.repository.DateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toKotlinLocalDate

/**
 * Día local del dispositivo (zona horaria del sistema, leída cada vez: así un cambio de zona
 * u hora se recoge en la siguiente comprobación). [today] se actualiza:
 * - cada [TICK_MS] mientras la app está viva (cubre la medianoche con la pantalla abierta), y
 * - al volver a primer plano ([refresh] desde `MainActivity.onResume`).
 */
class SystemDateProvider(scope: CoroutineScope) : DateProvider {

    private val _today = MutableStateFlow(readDate())
    override val today: StateFlow<LocalDate> = _today.asStateFlow()

    init {
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                refresh()
            }
        }
    }

    override fun currentDate(): LocalDate = readDate().also { _today.value = it }

    override fun nowMillis(): Long = System.currentTimeMillis()

    fun refresh() {
        _today.value = readDate()
    }

    private fun readDate(): LocalDate = java.time.LocalDate.now().toKotlinLocalDate()

    private companion object {
        const val TICK_MS = 30_000L
    }
}
