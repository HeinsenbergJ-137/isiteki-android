package com.isiteki.app.data.time

import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toKotlinLocalDate

/**
 * Día local del dispositivo (zona horaria del sistema, leída cada vez: así un cambio de zona
 * u hora se recoge en la siguiente comprobación). [today] se actualiza:
 * - cada [TICK_MS] mientras la app está viva (cubre la medianoche con la pantalla abierta), y
 * - al volver a primer plano ([refresh] desde `MainActivity.onResume`).
 *
 * En modo prueba (D-019, solo compilación debug) se le suma un desplazamiento de días: la «fecha
 * simulada». Con [allowOffset] = false (los datos reales) cualquier desplazamiento es un error.
 */
class SystemDateProvider(
    scope: CoroutineScope,
    private val allowOffset: Boolean = false,
    initialOffsetDays: Int = 0,
) : DateProvider {

    @Volatile
    private var offsetDays: Int = initialOffsetDays

    init {
        check(allowOffset || initialOffsetDays == 0) { "La fecha simulada solo existe con la base de prueba" }
    }

    private val _today = MutableStateFlow(readDate())
    override val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val _timeOfDay = MutableStateFlow(readTime())
    override val timeOfDay: StateFlow<LocalTime> = _timeOfDay.asStateFlow()

    init {
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                refresh()
            }
        }
    }

    override fun currentDate(): LocalDate = readDate().also { _today.value = it }

    /** Con fecha simulada se desplaza igual, para que `created_at` sea coherente con el día simulado. */
    override fun nowMillis(): Long =
        if (offsetDays == 0) {
            System.currentTimeMillis()
        } else {
            // Días de calendario en la zona local, no 24 h: con un cambio de horario por medio, el
            // instante sigue cayendo en el mismo día que [currentDate].
            java.time.ZonedDateTime.now().plusDays(offsetDays.toLong()).toInstant().toEpochMilli()
        }

    fun refresh() {
        _today.value = readDate()
        _timeOfDay.value = readTime()
    }

    /** Días que se suman al día real. Solo en modo prueba: con los datos reales lanza un error. */
    fun setOffsetDays(days: Int) {
        check(allowOffset) { "La fecha simulada solo existe con la base de prueba" }
        offsetDays = days
        refresh()
    }

    /** Días de la fecha simulada (0 con los datos reales): los avisos la pasan al reloj real (D-029). */
    val simulatedOffsetDays: Int get() = offsetDays

    /** Ahora en el reloj real, sin fecha simulada: para programar las alarmas (D-029). */
    override fun realNowMillis(): Long = System.currentTimeMillis()

    /** Día real del dispositivo, sin desplazamiento: para calcular la fecha simulada. */
    fun realDate(): LocalDate = java.time.LocalDate.now().toKotlinLocalDate()

    /** La fecha simulada solo desplaza días: la hora es la real. */
    private fun readTime(): LocalTime = java.time.LocalTime.now().let { LocalTime(it.hour, it.minute) }

    private fun readDate(): LocalDate = java.time.LocalDate.now().plusDays(offsetDays.toLong()).toKotlinLocalDate()

    private companion object {
        const val TICK_MS = 30_000L
    }
}
