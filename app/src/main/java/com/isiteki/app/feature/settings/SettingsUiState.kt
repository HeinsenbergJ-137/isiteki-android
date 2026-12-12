package com.isiteki.app.feature.settings

import com.isiteki.app.domain.model.DEFAULT_LIFE_HORIZON_YEARS
import com.isiteki.app.domain.model.FutureSelf
import com.isiteki.app.domain.repository.ScenarioInfo
import com.isiteki.app.domain.rules.emptyFutureSelf
import com.isiteki.app.ui.components.SystemNoticeUi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Sección DEPURACIÓN (D-019). `null` en la compilación release: la sección no se muestra. */
data class DebugUi(
    val testMode: Boolean,
    /** `MAR 08 DIC (+6 días)`. */
    val simulatedDate: String = "",
    /** `RACHA 6 · RÉCORD 6 · ESCUDO ◆ · SEMANA 69 %`. */
    val status: String = "",
    val scenarios: List<ScenarioInfo> = emptyList(),
    val confirmReset: Boolean = false,
    /** Escribiendo: los botones se apagan hasta que termine. */
    val busy: Boolean = false,
    val error: String? = null,
    /** `Ver avisos programados` desplegado: una línea por aviso de las próximas 36 h (D-029); `null` = plegado. */
    val reminders: List<String>? = null,
    /** Resultado de `Disparar el siguiente aviso ahora`. */
    val firedReminder: String? = null,
    /** `Enfoque de 1 minuto` (D-032): las sesiones nuevas duran 1 min. */
    val oneMinuteFocus: Boolean = false,
)

data class SettingsUiState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate(2000, 1, 1),
    val name: String = "",
    val birthDate: LocalDate? = null,
    /** `15/06/1995`, o `—` sin fecha (perfiles anteriores a la Fase 4). */
    val birthLabel: String = "—",
    val horizonYears: Int = DEFAULT_LIFE_HORIZON_YEARS,
    /** Las 4 áreas, en su orden; frase vacía si aún no se definió. */
    val futureSelf: List<FutureSelf> = emptyFutureSelf(),
    val reviewTime: LocalTime = LocalTime(8, 0),
    val morningReminder: Boolean = true,
    val eveningTime: LocalTime = LocalTime(21, 0),
    val eveningReminder: Boolean = true,
    /** `Avisos de hábitos` (D-029). */
    val habitAlarms: Boolean = true,
    /** «Avisos puntuales» concedido; si no, la fila `Avisos puntuales · NO ›`. */
    val exactAlarms: Boolean = true,
    /** Optimización de batería activa (D-038): la línea `[Optimización de batería activa. …]` con `AJUSTAR`. */
    val batteryOptimized: Boolean = false,
    /** Android 14+ deja abrir la pantalla completa de una alarma (D-042). */
    val fullScreenAlarms: Boolean = true,
    val hardMode: Boolean = true,
    /** `Sonidos` al marcar (D-030). */
    val sounds: Boolean = true,
    /** `Modo sereno activo hasta el jueves` (D-037), solo informativo; `null` si no está activo. */
    val sereneLine: String? = null,
    val version: String = "",
    /** `[ SISTEMA ] Ajuste guardado.` tras cada cambio guardado. */
    val notice: SystemNoticeUi? = null,
    val debug: DebugUi? = null,
)

/** Efectos de un solo uso que solo la app puede hacer (cambiar de base y volver a abrir la interfaz). */
sealed interface SettingsEffect {
    data class SwitchTestMode(val enabled: Boolean) : SettingsEffect
    data object RestartUi : SettingsEffect
}
