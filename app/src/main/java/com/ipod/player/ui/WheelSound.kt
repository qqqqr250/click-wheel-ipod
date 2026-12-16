package com.ipod.player.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.ipod.player.R
import com.ipod.player.data.Diag

/**
 * The short mechanical tick the wheel makes. It is mixed as media-volume
 * sonification, so it never takes audio focus away from the song that is
 * playing and follows the same volume the music uses (system/sonification
 * volume is often muted on phones even when music is audible).
 */
object WheelSound {

    @Volatile var enabled: Boolean = true

    private var pool: SoundPool? = null
    private var sampleId: Int = 0

    @Volatile private var loaded: Boolean = false

    fun init(context: Context) {
        if (pool != null) return
        runCatching {
            val soundPool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .build()
            soundPool.setOnLoadCompleteListener { _, id, status ->
                if (status == 0) {
                    loaded = true
                } else {
                    Diag.w("WheelSound", "click sample failed to load (status $status, id $id)")
                }
            }
            sampleId = soundPool.load(context.applicationContext, R.raw.wheel_click, 1)
            pool = soundPool
        }.onFailure { Diag.w("WheelSound", "SoundPool init failed", it) }
    }

    fun play() {
        if (!enabled) return
        val soundPool = pool ?: return
        if (!loaded) return
        soundPool.play(sampleId, 0.6f, 0.6f, 1, 0, 1f)
    }
}
