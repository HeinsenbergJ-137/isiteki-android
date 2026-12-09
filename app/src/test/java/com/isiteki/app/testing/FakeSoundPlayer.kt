package com.isiteki.app.testing

import com.isiteki.app.domain.repository.SoundPlayer
import com.isiteki.app.domain.rules.CelebrationSound

/** Sonidos en memoria: qué sonó y si el timbre está activo. */
class FakeSoundPlayer(var ringerAudible: Boolean = true) : SoundPlayer {
    val played = mutableListOf<CelebrationSound>()

    override fun isRingerAudible(): Boolean = ringerAudible

    override fun play(sound: CelebrationSound) {
        played += sound
    }
}
