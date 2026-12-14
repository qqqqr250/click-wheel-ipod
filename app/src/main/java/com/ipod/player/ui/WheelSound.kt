package com.ipod.player.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.ipod.player.R

/**
 * The short mechanical tick the wheel makes. It is mixed as a sonification, so
 * it never takes audio focus away from the song that is playing.
 */
object WheelSound {

    @Volatile var enabled: Boolean = true

    private var pool: SoundPool? = null
    private var sampleId: Int = 0

    @Volatile private var loaded: Boolean = false

    fun init(context: Context) {
        if (pool != null) return
        val soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        soundPool.setOnLoadCompleteListener { _, id, status ->
            if (status == 0 && id == sampleId) loaded = true
        }
        sampleId = soundPool.load(context.applicationContext, R.raw.wheel_click, 1)
        pool = soundPool
    }

    fun play() {
        if (!enabled || !loaded) return
        pool?.play(sampleId, 0.42f, 0.42f, 1, 0, 1f)
    }
}
