package com.isiteki.app.domain.repository

import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.rules.Reminder
import kotlinx.coroutines.flow.Flow

// Contrato de las herramientas de DEPURACIÓN (D-019). Solo existen en la compilación debug: en
// release el contenedor no tiene ninguna (`null`) y Ajustes no muestra la sección.

/** Escenario de prueba: un historial preparado para probar racha, escudo o semana sin esperar días. */
data class ScenarioInfo(val id: String, val title: String, val description: String)

interface DebugTools {
    /** Si la app usa ahora la base de prueba. */
    val isTestMode: Boolean

    val scenarios: List<ScenarioInfo>

    /** Días que la fecha simulada se separa de hoy (0 = hoy real). Solo con la base de prueba. */
    fun observeOffsetDays(): Flow<Int>

    /** Mueve la fecha simulada [delta] días. Lanza un error con la base real. */
    suspend fun shiftDays(delta: Int)

    /** Vuelve la fecha simulada a hoy. Lanza un error con la base real. */
    suspend fun resetSimulatedDate()

    /**
     * Vacía la base de prueba y la deja con el escenario [id] (perfil, hábitos, historial y fecha
     * simulada). Escribe directamente en Room, sin la ventana de registro. Lanza un error con la base real.
     */
    suspend fun loadScenario(id: String)

    /**
     * Borra todos los datos reales (base y ajustes) para volver a la configuración inicial. Es la
     * única herramienta que toca la base real, y solo con el modo prueba apagado.
     */
    suspend fun resetRealData()

    /**
     * Avisos de las próximas 36 h con los datos y la fecha (simulada o no) del modo activo (D-029):
     * `Ver avisos programados`.
     */
    suspend fun upcomingReminders(): List<Reminder>

    /** Muestra ya el siguiente aviso y lo devuelve; `null` si no hay ninguno en 36 h (`Disparar el siguiente aviso ahora`). */
    suspend fun fireNextReminder(): Reminder?

    /** `Enfoque de 1 minuto` (D-032): las sesiones nuevas duran 1 min para probar el final. */
    fun observeOneMinuteFocus(): Flow<Boolean>

    suspend fun setOneMinuteFocus(enabled: Boolean)

    /**
     * `Simular hito` (D-034): la celebración grande de un hito de tipo [type] con los datos de ahora, sin
     * guardarse. Se ve encima de cualquier pantalla hasta tocarla.
     */
    suspend fun simulateMilestone(type: MilestoneType)

    /** El hito simulado que se está mostrando, o `null`. */
    fun observeSimulatedMilestone(): Flow<Milestone?>

    /** Se tocó la celebración simulada: desaparece sin dejar rastro. */
    fun clearSimulatedMilestone()
}
