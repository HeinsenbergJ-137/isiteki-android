package com.isiteki.app.domain.usecase

import com.isiteki.app.domain.repository.SettingsRepository
import com.isiteki.app.domain.repository.SoundPlayer
import com.isiteki.app.domain.rules.taskDoneSound
import kotlinx.coroutines.flow.first

/**
 * Sonido de una tarea recién completada (D-041), compartido por TAREAS y por el bloque de Hoy. Suena
 * `marca` salvo con `Sonidos` apagado o con el móvil en silencio o en vibración (D-030).
 */
class TaskDoneCue(private val settings: SettingsRepository, private val sounds: SoundPlayer) {
    /** Se llama solo tras un `TaskResult.Ok` al completar: nunca al tocar ni al desmarcar. */
    suspend fun play() {
        val soundOn = settings.observe().first().soundsEnabled && sounds.isRingerAudible()
        taskDoneSound(soundOn)?.let(sounds::play)
    }
}
