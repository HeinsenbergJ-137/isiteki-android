package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.MilestoneRepository
import com.isiteki.app.domain.rules.achievedMilestones
import com.isiteki.app.domain.rules.celebrationQueue
import com.isiteki.app.domain.rules.computeProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Hitos de la celebración grande (D-034). Es un caso de uso (ARCHITECTURE.md §3.3): junta el progreso
 * (`JournalRepository`) y la tabla de hitos para la cola de la pantalla.
 *
 * Quién guarda los hitos: **cada escritura de progreso** (registro desde Hoy, Mes, el `HECHO` de un aviso
 * o del enfoque, y la revisión) los evalúa dentro de su propia transacción, antes y después de escribir
 * (`MilestoneLedger`). Además, el contenedor llama a [check] con cada emisión del progreso
 * (`AppContainer.startMilestones`) para lo que no viene de una escritura: la primera apertura tras la
 * v8, un perfil nuevo o un escenario, y un día que llega con registros de fecha futura (D-011). [check]
 * no usa la emisión: relee todo en una transacción, así que cancelarla a mitad no deja nada a medias.
 */
class CheckMilestones(
    private val journal: JournalRepository,
    private val milestones: MilestoneRepository,
) {
    /**
     * El progreso que se vigila: [check] con cada emisión (solo como aviso de que algo cambió). Solo
     * emite si cambia algo que decide un hito (día, perfil, hábitos, registros o revisiones): editar
     * «Lo mejor del día» no relee el historial.
     */
    fun inputs(): Flow<Journal> = journal.observe().map { it.copy(notes = emptyList()) }.distinctUntilChanged()

    /** Evalúa y guarda los hitos con los datos de este momento, en una transacción (siembra incluida). */
    suspend fun check() = milestones.evaluate()

    /** Comprueba ahora. */
    suspend operator fun invoke() = check()

    /**
     * Cola de celebraciones pendientes, del hito más grande al más pequeño (`celebrationQueue`): la
     * pantalla muestra la primera y, al tocar, llama a [markCelebrated]. Un hito deshecho al desmarcar
     * antes de verlo no sale.
     */
    fun queue(): Flow<List<Milestone>> = combine(milestones.observeMilestones(), journal.observe()) { stored, j ->
        if (j.profile == null) emptyList() else celebrationQueue(stored, achievedIn(j).map { it.id }.toSet())
    }

    /** Todos los hitos guardados (Personaje: `HITOS (5)` con los celebrados y su fecha). */
    fun observeAll(): Flow<List<Milestone>> = milestones.observeMilestones()

    /** El hito [id] se mostró: no vuelve nunca. */
    suspend fun markCelebrated(id: String) = milestones.markCelebrated(id)

    private fun achievedIn(j: Journal): List<Milestone> =
        achievedMilestones(j.logs, computeProgress(j.habits, j.logs, j.reviews, j.today).streak, j.today)
}
