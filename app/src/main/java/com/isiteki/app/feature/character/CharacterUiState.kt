package com.isiteki.app.feature.character

import com.isiteki.app.domain.model.Area

/** El camino hacia el yo futuro (D-033): `18 %` y el relleno de la silueta derecha (0 a 1). */
data class FutureUi(val percent: String, val fill: Float)

/** Fila de un área en `TUS HORAS`; [phrase] y lo demás solo se ven con la fila desplegada. */
data class AreaRowUi(
    val area: Area,
    /** `MENTE`. */
    val label: String,
    val level: Int,
    val isMastery: Boolean,
    /** `NV 07 · C`: el nivel con su rango (D-039); con 1.000 h o más, solo `DOMINIO`. */
    val levelLabel: String,
    /** `0 h · te faltan 5 h para el 2`: sin repetir el nombre del área. */
    val progressText: String,
    val progress: Float,
    /** Frase del yo futuro, o `null` si aún no tiene (`Sin frase · añadir ›`). */
    val phrase: String?,
    /** `Hacia tu yo futuro: 42 de 500 h (8 %)`, o `null` sin frase. */
    val towardFuture: String?,
    /** `Entrenar · 38 h`, de más a menos horas. */
    val habits: List<String>,
    /** `Últimos 30 días: 11 h`. */
    val recent: String,
    val expanded: Boolean = false,
)

data class CharacterUiState(
    val loading: Boolean = true,
    val level: Int = 1,
    /** Partículas de TÚ HOY y halo, según el nivel global. */
    val particles: Int = 0,
    val halo: Boolean = false,
    /** `null` sin ninguna frase: en su lugar `Define tu yo futuro` con `EMPEZAR`. */
    val future: FutureUi? = null,
    /** `TUS HORAS · 186 h en total`. */
    val hoursTitle: String = "TUS HORAS · 0 h en total",
    val areas: List<AreaRowUi> = emptyList(),
    /** `RÉCORD DE RACHA 23 · MEJOR SEMANA 96 % · SEMANAS QUE CONTARON 14`. */
    val records: String = "",
    /** `30 DÍAS · 12 ene 2027`, del más reciente al más antiguo. */
    val milestones: List<String> = emptyList(),
    val milestonesOpen: Boolean = false,
)
