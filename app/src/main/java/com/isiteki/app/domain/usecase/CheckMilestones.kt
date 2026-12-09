package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.MilestoneRepository
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.rules.achievedMilestones
import com.isiteki.app.domain.rules.celebrationQueue
import com.isiteki.app.domain.rules.computeProgress
import com.isiteki.app.domain.rules.milestonesToStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/**
 * Hitos de la celebración grande (D-034). Es un caso de uso (ARCHITECTURE.md §3.3): coordina el
 * progreso (`JournalRepository`), la tabla de hitos y la marca de «primera vez» en los ajustes locales,
 * que no caben en una sola transacción.
 *
 * El contenedor llama a [check] con **cada** emisión del progreso (`AppContainer.startMilestones`): al
 * abrir la app y después de cada registro, venga de Hoy, Mes, la revisión, el `HECHO` de un aviso o el
 * del enfoque, a tiempo o tarde (AYER). Así ningún camino de escritura tiene que acordarse de llamarlo.
 * Si el proceso muere antes de comprobar un registro hecho desde una notificación, la comprobación al
 * abrir la app lo encuentra con su día real.
 */
class CheckMilestones(
    private val journal: JournalRepository,
    private val milestones: MilestoneRepository,
    private val settings: SettingsRepository,
) {
    /** El progreso que se vigila: [check] con cada emisión. */
    fun inputs(): Flow<Journal> = journal.observe()

    /**
     * Guarda los hitos nuevos de [j]. La **primera vez** para un perfil (la migración a la v8, un perfil
     * nuevo o un escenario de DEPURACIÓN) guarda todo lo ya alcanzado como celebrado, sin mostrarlo, y
     * anota el perfil en los ajustes del modo activo. Después, lo nuevo queda pendiente de celebrar.
     */
    suspend fun check(j: Journal) {
        val profile = j.profile ?: return
        val seeded = settings.observe().first().milestonesSeededFor == profile.id
        val stored = milestones.getMilestones().map { it.id }.toSet()
        val toStore = milestonesToStore(achievedIn(j), stored, firstTime = !seeded)
        if (seeded && toStore.isEmpty()) return
        val written = milestones.record(profile.id, toStore)
        if (written && !seeded) settings.markMilestonesSeeded(profile.id)
    }

    /** Comprueba ahora con el progreso de este momento. */
    suspend operator fun invoke() = check(journal.observe().first())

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
