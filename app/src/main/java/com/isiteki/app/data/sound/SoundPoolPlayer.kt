package com.isiteki.app.data.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.isiteki.app.R
import com.isiteki.app.domain.repository.SoundPlayer
import com.isiteki.app.domain.rules.CelebrationSound

/**
 * Sonidos de las celebraciones con `SoundPool` (D-030), como sonidos de interfaz
 * (`USAGE_ASSISTANCE_SONIFICATION`). Se cargan al crearse: un sonido aún sin cargar no suena.
 */
class SoundPoolPlayer(context: Context) : SoundPlayer {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val ids: Map<CelebrationSound, Int> = mapOf(
        CelebrationSound.MARK to pool.load(appContext, R.raw.marca, 1),
        CelebrationSound.DAY_COUNTS to pool.load(appContext, R.raw.dia_cuenta, 1),
        CelebrationSound.FULL_DAY to pool.load(appContext, R.raw.dia_completo, 1),
        CelebrationSound.MILESTONE to pool.load(appContext, R.raw.hito, 1),
    )

    override fun isRingerAudible(): Boolean = audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL

    override fun play(sound: CelebrationSound) {
        val id = ids[sound] ?: return
        pool.play(id, 1f, 1f, 1, 0, 1f)
    }
}
