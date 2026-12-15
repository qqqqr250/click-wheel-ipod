package com.ipod.player.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ipod.player.data.Diag
import com.ipod.player.data.RemoteAudio
import com.ipod.player.data.SabrDownload
import com.ipod.player.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

data class StreamError(val song: Song, val message: String)

enum class RepeatMode(val label: String) {
    Off("Off"),
    All("All"),
    One("One"),
}

enum class SleepTimerOption(val label: String, val minutes: Int) {
    Off("Off", 0),
    Min15("15 min", 15),
    Min30("30 min", 30),
    Min45("45 min", 45),
    Min60("60 min", 60),
    EndOfTrack("End of track", -1),
}

/**
 * Owns the single MediaPlayer and exposes playback state to Compose.
 * All methods are expected to be called on the main thread.
 */
object Player {

    private const val STREAM_USER_AGENT =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/26.0 Safari/605.1.15"

    private var mediaPlayer: MediaPlayer? = null
    private var mediaSource: SabrDownload? = null
    private var appContext: Context? = null
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var streamToken = 0

    /** Resolves a fresh audio URL for a remote track. Set by the UI layer. */
    var streamResolver: (suspend (Song, Boolean) -> RemoteAudio)? = null

    var current by mutableStateOf<Song?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var streamError by mutableStateOf<StreamError?>(null)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var queue by mutableStateOf<List<Song>>(emptyList())
        private set
    var shuffled by mutableStateOf(false)
        private set
    var repeatMode by mutableStateOf(RepeatMode.Off)
    var sleepTimer by mutableStateOf(SleepTimerOption.Off)
        private set
    var sleepRemainingMs by mutableStateOf(0L)
        private set

    private var queueIndex = -1
    private var sleepRunnable: Runnable? = null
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
            if (isLoading) return
            when {
                queueIndex >= 0 && queue.isNotEmpty() -> startAt(queueIndex)
                queue.isNotEmpty() -> startAt(0)
            }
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

    fun setSleepTimerOption(option: SleepTimerOption) {
        cancelSleepTimer()
        sleepTimer = option
        sleepRemainingMs = 0
        if (option.minutes <= 0) return

        val total = option.minutes * 60_000L
        val started = SystemClock.elapsedRealtime()
        sleepRemainingMs = total
        val runnable = object : Runnable {
            override fun run() {
                val left = total - (SystemClock.elapsedRealtime() - started)
                sleepRemainingMs = left.coerceAtLeast(0L)
                if (left <= 0L) {
                    cancelSleepTimer()
                    sleepTimer = SleepTimerOption.Off
                    sleepRemainingMs = 0
                    pause()
                } else {
                    handler.postDelayed(this, 500L)
                }
            }
        }
        sleepRunnable = runnable
        handler.post(runnable)
    }

    private fun cancelSleepTimer() {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        sleepRunnable = null
    }

    fun release() {
        streamToken++
        stopTicker()
        cancelSleepTimer()
        releasePlayer()
        abandonFocus()
        queue = emptyList()
        queueIndex = -1
        current = null
        isPlaying = false
        isLoading = false
        streamError = null
        positionMs = 0
        durationMs = 0
        shuffled = false
        sleepTimer = SleepTimerOption.Off
        sleepRemainingMs = 0
        notifyChanged()
    }

    fun clearStreamError() {
        streamError = null
    }

    private fun startAt(index: Int) {
        val song = queue.getOrNull(index) ?: return
        val context = appContext ?: return
        queueIndex = index
        streamToken++
        val token = streamToken

        releasePlayer()
        current = song
        positionMs = 0
        durationMs = song.durationMs
        isPlaying = false
        isLoading = false
        streamError = null
        notifyChanged()

        if (song.isRemote) {
            loadRemote(song, token, forceDirect = false)
        } else {
            prepare(song, token) { mp -> mp.setDataSource(context, song.uri) }
        }
    }

    private fun loadRemote(
        song: Song,
        token: Int,
        forceDirect: Boolean,
        sabrRetried: Boolean = false,
    ) {
        Diag.i("Player", "resolve \"${song.title}\" direct=$forceDirect")
        val resolver = streamResolver
        if (resolver == null) {
            Diag.w("Player", "no stream resolver installed")
            streamError = StreamError(song, "YouTube Music playback isn't ready. Try again.")
            notifyChanged()
            return
        }
        isLoading = true
        notifyChanged()
        scope.launch {
            val result = runCatching { resolver(song, forceDirect) }
            handler.post {
                if (token != streamToken || current?.id != song.id) return@post
                isLoading = false
                result.onSuccess { audio ->
                    if (audio.durationMs > 0) durationMs = audio.durationMs
                    val sabr = audio.sabr
                    val context = appContext
                    if (sabr != null && context != null) {
                        val source = SabrDownload(context, song.videoId.orEmpty(), sabr)
                        mediaSource = source
                        source.start(scope)
                        scope.launch {
                            val ready = runCatching { source.awaitReady() }
                            handler.post {
                                if (token != streamToken || current?.id != song.id) {
                                    source.close()
                                    return@post
                                }
                                ready.onSuccess {
                                    prepare(song, token) { mp -> mp.setDataSource(source) }
                                }.onFailure { error ->
                                    source.close()
                                    if (mediaSource === source) mediaSource = null
                                    // The SABR path needs a WebView-minted token.
                                    // A one-off config rejection is worth one fresh
                                    // attempt before giving up on the protected path.
                                    val malformedConfig =
                                        error.message?.contains("malformed_config") == true
                                    if (!forceDirect && malformedConfig && !sabrRetried) {
                                        Diag.w(
                                            "Player",
                                            "SABR config rejected, retrying protected path",
                                        )
                                        loadRemote(song, token, false, sabrRetried = true)
                                        return@post
                                    }
                                    // When YouTube rejects the token itself, retry
                                    // once with the direct-URL client instead of
                                    // showing an error.
                                    if (!forceDirect) {
                                        Diag.w(
                                            "Player",
                                            "SABR stream failed, retrying direct: " +
                                                (error.message ?: error.javaClass.simpleName),
                                        )
                                        loadRemote(song, token, forceDirect = true)
                                        return@post
                                    }
                                    Diag.w(
                                        "Player",
                                        "playback failed: " +
                                            (error.message ?: error.javaClass.simpleName),
                                    )
                                    isPlaying = false
                                    isLoading = false
                                    streamError = StreamError(
                                        song,
                                        error.message?.takeIf { it.isNotBlank() }
                                            ?: "Can't play this track from YouTube Music.",
                                    )
                                    notifyChanged()
                                }
                            }
                        }
                    } else {
                        prepare(song, token) { mp ->
                            val ctx = appContext
                            if (ctx != null) {
                                mp.setDataSource(
                                    ctx,
                                    android.net.Uri.parse(audio.url),
                                    mapOf(
                                        "User-Agent" to STREAM_USER_AGENT,
                                        "Referer" to "https://www.youtube.com/",
                                        "Origin" to "https://www.youtube.com",
                                    ),
                                )
                            } else {
                                mp.setDataSource(audio.url)
                            }
                        }
                    }
                }.onFailure { error ->
                    isPlaying = false
                    streamError = StreamError(
                        song,
                        error.message?.takeIf { it.isNotBlank() }
                            ?: "Can't play this track from YouTube Music.",
                    )
                    notifyChanged()
                }
            }
        }
    }

    private fun prepare(song: Song, token: Int, setDataSource: (MediaPlayer) -> Unit) {
        val mp = MediaPlayer()
        mediaPlayer = mp
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        mp.setOnPreparedListener {
            if (token != streamToken) return@setOnPreparedListener
            Diag.i("Player", "playing ${song.title} (${it.duration} ms)")
            try {
                it.start()
                isPlaying = true
                isLoading = false
                durationMs = it.duration.toLong()
                startTicker()
                requestFocus()
            } catch (_: IllegalStateException) {
            }
            notifyChanged()
        }
        mp.setOnCompletionListener {
            if (token != streamToken) return@setOnCompletionListener
            if (sleepTimer == SleepTimerOption.EndOfTrack) {
                sleepTimer = SleepTimerOption.Off
                isPlaying = false
                positionMs = durationMs
                stopTicker()
                notifyChanged()
                return@setOnCompletionListener
            }
            when (repeatMode) {
                RepeatMode.One -> {
                    if (song.isRemote) {
                        // Remote streams may not support seeking, so resolve a
                        // fresh URL for the same track instead.
                        startAt(queueIndex)
                    } else {
                        try {
                            it.seekTo(0)
                            it.start()
                            isPlaying = true
                            positionMs = 0
                            startTicker()
                            requestFocus()
                        } catch (_: IllegalStateException) {
                            isPlaying = false
                            stopTicker()
                        }
                        notifyChanged()
                    }
                }

                RepeatMode.All -> next()

                RepeatMode.Off -> {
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
            }
        }
        mp.setOnErrorListener { _, what, extra ->
            Diag.w("Player", "MediaPlayer error $what/$extra on ${song.title}")
            if (token == streamToken) {
                isPlaying = false
                isLoading = false
                if (song.isRemote) {
                    streamError = StreamError(
                        song,
                        "YouTube Music stopped this track (error $what/$extra).",
                    )
                }
                notifyChanged()
            }
            true
        }
        try {
            setDataSource(mp)
            mp.prepareAsync()
        } catch (e: Exception) {
            isPlaying = false
            isLoading = false
            mediaPlayer = null
            try {
                mp.release()
            } catch (_: Exception) {
            }
            mediaSource?.close()
            mediaSource = null
            if (song.isRemote) {
                streamError = StreamError(
                    song,
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "Can't play this track from YouTube Music.",
                )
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
        mediaSource?.close()
        mediaSource = null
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
