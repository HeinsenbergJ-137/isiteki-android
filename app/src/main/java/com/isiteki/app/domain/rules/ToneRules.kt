package com.isiteki.app.domain.rules

import com.isiteki.app.domain.model.Area

// Textos de producto que dependen del momento (D-015). La Fase 5 añade el tono completo
// (duro, normal y sereno); aquí solo los que ya usa la pantalla Hoy. Secos y en segunda persona.

/** Al cumplir: `+45 min a Cuerpo. Esto se queda.` Igual en todos los modos. */
fun completionMessage(minutes: Int, area: Area): String = "+${formatDuration(minutes.toLong())} a ${area.displayName}. Esto se queda."

/** Al marcar ayer desde la pestaña AYER: `+45 min a Cuerpo. Tarde, pero cuenta.` Recompensa menor que a tiempo. */
fun lateCompletionMessage(minutes: Int, area: Area): String =
    "+${formatDuration(minutes.toLong())} a ${area.displayName}. Tarde, pero cuenta."

/** Pestaña AYER en solo lectura (revisión confirmada, D-003). */
const val YESTERDAY_CLOSED = "Ayer ya está cerrado."

/** Línea del modo duro bajo la cabecera de Hoy. */
const val HARD_MODE_HEADER = "Esta semana no vuelve."

/** Bajo la racha si hoy aún no hay nada marcado. */
const val ONE_HABIT_IS_ENOUGH = "Un hábito basta para que hoy cuente."

/** Explicación de la racha (hoja inferior). */
val STREAK_EXPLANATION: List<String> = listOf(
    "Tu racha sube cada día que cumples al menos 1 hábito.",
    "Tienes 1 escudo por semana: salva un día fallado él solo.",
    "Tu récord no se pierde nunca.",
)
