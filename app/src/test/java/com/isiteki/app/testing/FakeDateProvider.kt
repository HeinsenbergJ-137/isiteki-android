package com.isiteki.app.testing

import com.isiteki.app.domain.time.DateProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Reloj falso. Separa el reloj real ([clock]) del día publicado en pantalla ([today]), como el
 * proveedor real, que solo publica en su refresco periódico o al leer el reloj.
 */
class FakeDateProvider(start: LocalDate) : DateProvider {
    private val _today = MutableStateFlow(start)
    override val today: StateFlow<LocalDate> = _today
    private var clock: LocalDate = start
    private val publishedTime = MutableStateFlow(LocalTime(12, 0))
    override val timeOfDay: StateFlow<LocalTime> = publishedTime

    /** Cambia la hora del día publicada (mediodía por defecto). */
    fun setTime(time: LocalTime) {
        publishedTime.value = time
    }
    var millis = 1_000L

    /** Cambia el reloj y lo publica (refresco inmediato). */
    fun set(date: LocalDate) {
        clock = date
        _today.value = date
    }

    /** Cambia solo el reloj: la pantalla aún muestra el día anterior (p. ej., 00:00:05). */
    fun advanceClockOnly(date: LocalDate) {
        clock = date
    }

    private var advanceAfterReads: Pair<Int, LocalDate>? = null

    /**
     * Cambia el reloj a [date] justo después de la lectura número [reads] (contando desde ahora):
     * simula una medianoche que cae a mitad de una operación.
     */
    fun advanceAfterReads(reads: Int, date: LocalDate) {
        advanceAfterReads = reads to date
    }

    /** Lecturas del reloj ([currentDate]) hechas hasta ahora. */
    var dateReads = 0
        private set

    /** Como el real: lee el reloj y publica el resultado. */
    override fun currentDate(): LocalDate = clock.also {
        dateReads++
        _today.value = it
        advanceAfterReads?.let { (left, next) ->
            if (left <= 1) {
                clock = next
                advanceAfterReads = null
            } else {
                advanceAfterReads = left - 1 to next
            }
        }
    }

    /** Fecha simulada en ms (D-019): [nowMillis] se desplaza; [realNowMillis] no. */
    var simulatedShiftMillis = 0L

    override fun nowMillis(): Long = ++millis + simulatedShiftMillis

    override fun realNowMillis(): Long = ++millis
}
