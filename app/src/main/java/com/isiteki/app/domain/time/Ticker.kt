package com.isiteki.app.domain.time

import com.isiteki.app.domain.rules.FocusSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile

/**
 * El ahora del reloj real ([DateProvider.realNowMillis]) cada [periodMs] mientras se recoge (la
 * cuenta atrás del enfoque, D-032). Solo marca el ritmo: el valor que se pinta sale siempre de
 * `remaining(now)`.
 */
fun DateProvider.ticks(periodMs: Long = 1_000L): Flow<Long> = flow {
    while (true) {
        emit(realNowMillis())
        delay(periodMs)
    }
}

/**
 * El ahora para pintar [session] (D-032): cada segundo mientras corre y hasta que se cumple el
 * tiempo (la última marca ya es la del final); una sola lectura si no hay sesión o está en pausa.
 */
fun DateProvider.focusClock(session: FocusSession?): Flow<Long> =
    if (session == null || session.isPaused) {
        flow { emit(realNowMillis()) }
    } else {
        ticks().transformWhile { now ->
            emit(now)
            !session.isFinished(now)
        }
    }
