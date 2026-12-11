package com.ipod.player.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ipod.player.data.Song

/**
 * Owns the single MediaPlayer and exposes playback state to Compose.
 * All methods are expected to be called on the main thread.
 */
object Player {

    private var mediaPlayer: MediaPlayer? = null
    private var appContext: Context? = null
    private val handler = Handler(Looper.getMainLooper())

    var current by mutableStateOf<Song?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var queue by mutableStateOf<List<Song>>(emptyList())
        private set
    var shuffled by mutableStateOf(false)
        private set

    private var queueIndex = -1
    private var onStateChanged: (() -> Unit)? = null
    private var focusRequest: AudioFocusRequest? = null

    private val ticker = object : Runnable {
        override fun run() {
            val mp = mediaPlayer ?: return
            try {
                positionMs = mp.currentPosition.toLong()
                durationMs = mp.duration.toLong()
            } catch (_: IllegalStateException) {
                return
            }
            handler.postDelayed(this, 400)
        }
    }

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    /** Used by [PlaybackService] to refresh the notification. */
    fun setStateListener(listener: (() -> Unit)?) {
        onStateChanged = listener
    }

    fun hasLoaded(): Boolean = mediaPlayer != null

    fun play(items: List<Song>, startIndex: Int, shuffle: Boolean = false) {
        if (items.isEmpty()) return
        val list = if (shuffle) items.shuffled() else items
        val index = if (shuffle) 0 else startIndex.coerceIn(0, items.size - 1)
        queue = list
        shuffled = shuffle
        startAt(index)
        appContext?.let { PlaybackService.ensureRunning(it) }
    }

    fun toggle() {
        val mp = mediaPlayer
        if (mp == null) {
            if (queue.isNotEmpty()) startAt(0)
            return
        }
        try {
            if (mp.isPlaying) pause() else resume()
        } catch (_: IllegalStateException) {
            // Player in a bad state; restart the current track.
            if (queueIndex >= 0 && queue.isNotEmpty()) startAt(queueIndex)
        }
    }

    fun resume() {
        val mp = mediaPlayer ?: return
        try {
            mp.start()
            isPlaying = true
            requestFocus()
            startTicker()
            notifyChanged()
        } catch (_: IllegalStateException) {
        }
    }

    fun pause() {
        val mp = mediaPlayer ?: return
        try {
            if (mp.isPlaying) mp.pause()
        } catch (_: IllegalStateException) {
        }
        isPlaying = false
        stopTicker()
        notifyChanged()
    }

    fun next() {
        if (queue.isEmpty()) return
        startAt((queueIndex + 1) % queue.size)
    }

    fun previous() {
        // Like the iPod: restart the track when we are well into it.
        if (positionMs > 3_000) {
            seekTo(0)
            return
        }
        if (queue.isEmpty()) return
        startAt((queueIndex - 1 + queue.size) % queue.size)
    }

    fun seekTo(ms: Long) {
        val mp = mediaPlayer ?: return
        try {
            mp.seekTo(ms.toInt())
            positionMs = ms
        } catch (_: IllegalStateException) {
        }
    }

    fun release() {
        stopTicker()
        releasePlayer()
        abandonFocus()
        queue = emptyList()
        queueIndex = -1
        current = null
        isPlaying = false
        positionMs = 0
        durationMs = 0
        shuffled = false
        notifyChanged()
    }

    private fun startAt(index: Int) {
        val song = queue.getOrNull(index) ?: return
        val context = appContext ?: return
        queueIndex = index

        releasePlayer()
        current = song
        positionMs = 0
        durationMs = song.durationMs
        isPlaying = false
        notifyChanged()

        val mp = MediaPlayer()
        mediaPlayer = mp
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        mp.setOnPreparedListener {
            try {
                it.start()
                isPlaying = true
                durationMs = it.duration.toLong()
                startTicker()
                requestFocus()
            } catch (_: IllegalStateException) {
            }
            notifyChanged()
        }
        mp.setOnCompletionListener {
            if (queueIndex >= queue.size - 1) {
                // End of the queue: stop instead of looping forever.
                isPlaying = false
                positionMs = durationMs
                stopTicker()
                notifyChanged()
            } else {
                next()
            }
        }
        mp.setOnErrorListener { _, _, _ ->
            isPlaying = false
            notifyChanged()
            true
        }
        try {
            mp.setDataSource(context, song.uri)
            mp.prepareAsync()
        } catch (e: Exception) {
            isPlaying = false
            mediaPlayer = null
            try {
                mp.release()
            } catch (_: Exception) {
            }
            notifyChanged()
        }
    }

    private fun releasePlayer() {
        stopTicker()
        mediaPlayer?.let {
            try {
                it.reset()
                it.release()
            } catch (_: Exception) {
            }
        }
        mediaPlayer = null
    }

    private fun startTicker() {
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    private fun stopTicker() = handler.removeCallbacks(ticker)

    private fun notifyChanged() {
        onStateChanged?.invoke()
    }

    private fun requestFocus() {
        val context = appContext ?: return
        val am = context.getSystemService(AudioManager::class.java) ?: return
        // Reuse a single request: creating a new one makes Android deliver
        // AUDIOFOCUS_LOSS to the previous request, which would pause us.
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()

                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                        mediaPlayer?.setVolume(0.25f, 0.25f)

                    AudioManager.AUDIOFOCUS_GAIN ->
                        mediaPlayer?.setVolume(1f, 1f)
                }
            }
            .build()
            .also { focusRequest = it }
        am.requestAudioFocus(request)
    }

    private fun abandonFocus() {
        val context = appContext ?: return
        val request = focusRequest ?: return
        context.getSystemService(AudioManager::class.java)
            ?.abandonAudioFocusRequest(request)
    }
}
