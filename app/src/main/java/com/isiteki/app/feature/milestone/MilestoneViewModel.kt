package com.isiteki.app.feature.milestone

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isiteki.app.domain.model.Milestone
import com.isiteki.app.domain.model.MilestoneType
import com.isiteki.app.domain.repository.DebugTools
import com.isiteki.app.domain.repository.Journal
import com.isiteki.app.domain.repository.JournalRepository
import com.isiteki.app.domain.repository.LocalSettings
import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.repository.SoundPlayer
import com.isiteki.app.domain.rules.earnedLogs
import com.isiteki.app.domain.rules.globalLevel
import com.isiteki.app.domain.rules.milestoneSound
import com.isiteki.app.domain.rules.milestoneText
import com.isiteki.app.domain.rules.minutesByArea
import com.isiteki.app.domain.rules.particlesFor
import com.isiteki.app.domain.rules.totalMinutes
import com.isiteki.app.domain.rules.unlocksParticles
import com.isiteki.app.domain.usecase.CheckMilestones
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * La celebración grande que se ve ahora (D-034).
 *
 * @property key distingue cada celebración (el id del hito; `sim|…` si es simulada).
 * @property announce aún no ha sonado ni vibrado: se hace una sola vez por hito mostrado.
 * @property newParticles el nivel global desbloquea partículas: aparecen orbitando.
 */
data class CelebrationUi(
    val key: String,
    val title: String,
    val detail: String,
    val level: Int,
    val particles: Int,
    val halo: Boolean,
    val newParticles: Boolean,
    val announce: Boolean,
)

data class MilestoneUiState(val current: CelebrationUi? = null)

/**
 * Celebración grande (D-034): la primera de la cola de hitos pendientes, encima de cualquier pantalla.
 * Solo se cierra con un toque ([dismiss]), que la marca celebrada para siempre. En debug, `Simular hito`
 * pasa delante sin guardarse.
 */
class MilestoneViewModel(
    private val milestones: CheckMilestones,
    journal: JournalRepository,
    settings: SettingsRepository,
    private val sounds: SoundPlayer,
    private val debug: DebugTools?,
) : ViewModel() {

    /** Celebraciones que ya sonaron y vibraron. */
    private val announced = MutableStateFlow<Set<String>>(emptySet())

    /** Tocadas: no se vuelven a pintar mientras se guarda que están celebradas. */
    private val closed = MutableStateFlow<Set<String>>(emptySet())
    private var latestSettings = LocalSettings()

    val state: StateFlow<MilestoneUiState> = combine(
        milestones.queue(),
        journal.observe(),
        combine(settings.observe(), debug?.observeSimulatedMilestone() ?: flowOf(null), ::Pair),
        announced,
        closed,
    ) { queue, j, (prefs, simulated), done, hidden ->
        latestSettings = prefs
        val (key, head) = simulated?.let { "$SIMULATED_PREFIX${it.id}" to it }
            ?: queue.firstOrNull { it.id !in hidden }?.let { it.id to it }
            ?: return@combine MilestoneUiState()
        MilestoneUiState(celebrationUi(key, head, j, announce = key !in done))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MilestoneUiState())

    /**
     * La celebración [key] ya se ve: suena `hito` (con las reglas de silencio de D-030) una sola vez. La
     * vibración la hace la pantalla en el mismo momento.
     */
    fun onAnnounced(key: String) {
        if (key in announced.value) return
        announced.update { it + key }
        milestoneSound(latestSettings.soundsEnabled && sounds.isRingerAudible())?.let(sounds::play)
    }

    /** Toque en la celebración: se cierra y no vuelve nunca (la simulada, sin dejar rastro). */
    fun dismiss() {
        val key = state.value.current?.key ?: return
        if (key.startsWith(SIMULATED_PREFIX)) {
            announced.update { it - key }
            debug?.clearSimulatedMilestone()
            return
        }
        closed.update { it + key }
        viewModelScope.launch {
            try {
                milestones.markCelebrated(key)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No se guardó: vuelve a salir para no perder el hito.
                closed.update { it - key }
            }
        }
    }

    private companion object {
        const val SIMULATED_PREFIX = "sim|"
    }
}

/** Textos y silueta de la celebración de [m] con el progreso de ahora. */
private fun celebrationUi(key: String, m: Milestone, j: Journal, announce: Boolean): CelebrationUi {
    val earned = earnedLogs(j.logs, j.today)
    val text = milestoneText(m, totalMinutes(earned), m.area?.let { minutesByArea(earned).getValue(it) } ?: 0L)
    val level = if (m.type == MilestoneType.GLOBAL_LEVEL) m.value else globalLevel(j.logs, j.today).level
    val particles = particlesFor(level)
    return CelebrationUi(
        key = key,
        title = text.title,
        detail = text.detail,
        level = level,
        particles = particles.count,
        halo = particles.halo,
        newParticles = m.type == MilestoneType.GLOBAL_LEVEL && unlocksParticles(m.value),
        announce = announce,
    )
}
