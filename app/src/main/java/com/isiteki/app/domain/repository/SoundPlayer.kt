package com.isiteki.app.domain.repository

import com.isiteki.app.domain.rules.CelebrationSound

// Contrato del sonido de las celebraciones (D-030). La implementación con SoundPool está en `data/sound`.

interface SoundPlayer {
    /** El timbre del móvil suena: ni silencio ni vibración. */
    fun isRingerAudible(): Boolean

    fun play(sound: CelebrationSound)
}
