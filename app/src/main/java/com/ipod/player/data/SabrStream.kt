package com.ipod.player.data

import android.content.Context
import android.media.MediaDataSource
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.TreeMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Everything needed to fetch a YTMUSIC track through the SABR endpoint. */
data class SabrAudio(
    val serverUrl: String,
    val ustreamerConfig: String,
    val itag: Int,
    val lastModified: Long,
    val xtags: String?,
    val contentLength: Long,
    val durationMs: Long,
    val clientVersion: String,
    val poToken: String,
    val audioTrackId: String?,
)

/**
 * Downloads one audio track from YouTube's SABR endpoint into a temporary file
 * while it plays. The file lives in the app cache and is removed when playback
 * stops; it is buffering, not a saved download.
 *
 * Only media parts are requested (`enabledTrackTypesBitfield = 1`). The server
 * returns UMP frames; media segments are written in sequence order, which is
 * the fragmented-MP4 layout Android's MediaPlayer expects.
 */
class SabrDownload(
    context: Context,
    videoId: String,
    private val sabr: SabrAudio,
) : MediaDataSource() {

    private val file = File(
        context.cacheDir,
        "sabr-${videoId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }}.m4a",
    )
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val scopeLock = Any()
    private var raf: RandomAccessFile? = null
    private var job: Job? = null

    @Volatile private var finished = false
    @Volatile private var cancelled = false
    @Volatile private var failure: Throwable? = null
    @Volatile private var contiguousBytes = 0L
    @Volatile private var completedMediaSegments = 0
    @Volatile private var completedDurationMs = 0L
    @Volatile private var streamDurationMs = sabr.durationMs
    @Volatile private var firstRoundParsed = false

    // Downloader-thread state.
    private var nextSequence = 0
    private val pending = TreeMap<Int, PendingSegment>()
    private val headers = HashMap<Int, MediaHeaderInfo>()
    private val buffers = HashMap<Int, ByteArrayOutputStream>()
    @Volatile private var protectionStatus = 0
    private var nextUrl = sabr.serverUrl

    private data class MediaHeaderInfo(
        val headerId: Int,
        val isInitSeg: Boolean,
        val sequence: Int,
        val durationMs: Long,
        val contentLength: Long,
    )

    private data class PendingSegment(
        val data: ByteArray,
        val durationMs: Long,
        val init: Boolean,
    )

    fun start(scope: CoroutineScope) {
        synchronized(scopeLock) {
            if (job != null) return
            try {
                file.parentFile?.mkdirs()
                file.delete()
                raf = RandomAccessFile(file, "rw")
            } catch (t: Throwable) {
                failure = t
                finished = true
                return
            }
            job = scope.launch(Dispatchers.IO) {
                try {
                    downloadLoop()
                } catch (t: Throwable) {
                    if (!cancelled) failure = t
                } finally {
                    lock.withLock {
                        finished = true
                        changed.signalAll()
                    }
                }
            }
        }
    }

    /** Waits until the init segment and at least one media segment are ready. */
    suspend fun awaitReady(timeoutMs: Long = 25_000) = withContext(Dispatchers.IO) {
        try {
            withTimeout(timeoutMs) {
                while (!cancelled && !finished &&
                    (completedMediaSegments == 0 || !firstRoundParsed)
                ) {
                    failure?.let { throw it }
                    delay(40)
                }
            }
        } catch (t: Throwable) {
            failure?.let { throw it }
            throw t
        }
        failure?.let { throw it }
        if (cancelled) throw IOException("Playback was stopped.")
        if (completedMediaSegments == 0) {
            throw IOException("YouTube sent no audio in time.")
        }
        // SABR reports status 2 when the proof-of-origin token is not trusted.
        // The stream still delivers about a minute of audio before stalling, so
        // fail here and let the caller fall back to a direct URL.
        if (protectionStatus >= 2) {
            throw IOException("YouTube did not accept this stream.")
        }
    }

    override fun getSize(): Long = sabr.contentLength

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0 || position >= sabr.contentLength) return -1
        val startedAt = System.currentTimeMillis()
        lock.withLock {
            while (true) {
                if (cancelled) return -1
                val available = contiguousBytes
                if (position < available) {
                    val count = minOf(size.toLong(), available - position).toInt()
                    val source = raf ?: return -1
                    source.seek(position)
                    source.readFully(buffer, offset, count)
                    return count
                }
                failure?.let { throw IOException("YouTube stream failed.", it) }
                if (finished) return -1
                try {
                    changed.await(200, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return -1
                }
                if (System.currentTimeMillis() - startedAt > 30_000) {
                    throw IOException("YouTube stream stalled.")
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        return -1
    }

    override fun close() {
        cancelled = true
        synchronized(scopeLock) {
            job?.cancel()
            job = null
        }
        lock.withLock {
            finished = true
            try {
                raf?.close()
            } catch (_: Exception) {
            }
            raf = null
            changed.signalAll()
        }
        runCatching { file.delete() }
    }

    // ---------------------------------------------------------------- download

    private suspend fun downloadLoop() {
        var requestNumber = 0
        var emptyRounds = 0
        var selected = false
        var playerTimeMs = 0L

        while (requestNumber < 80 && !cancelled) {
            val body = buildRequest(playerTimeMs, selected)
            val url = appendParameter(nextUrl, "rn", requestNumber.toString())
            requestNumber++

            val response = post(url, body)
            var mediaParts = 0
            var completedThisRound = 0
            protectionStatus = 0
            val seenTypes = ArrayList<Int>()

            parseUmp(response) { type, payload ->
                seenTypes += type
                when (type) {
                    PART_MEDIA_HEADER -> {
                        val header = decodeMediaHeader(payload) ?: return@parseUmp
                        headers[header.headerId] = header
                    }

                    PART_MEDIA -> {
                        if (payload.isEmpty()) return@parseUmp
                        val headerId = payload[0].toInt() and 0xff
                        val header = headers[headerId] ?: return@parseUmp
                        val buffer = buffers.getOrPut(headerId) { ByteArrayOutputStream() }
                        buffer.write(payload, 1, payload.size - 1)
                        mediaParts++
                    }

                    PART_MEDIA_END -> {
                        if (payload.isEmpty()) return@parseUmp
                        val headerId = payload[0].toInt() and 0xff
                        val header = headers.remove(headerId) ?: return@parseUmp
                        val buffer = buffers.remove(headerId) ?: return@parseUmp
                        val data = buffer.toByteArray()
                        if (header.contentLength > 0 && data.size.toLong() != header.contentLength) {
                            return@parseUmp
                        }
                        if (!cancelled && header.sequence >= nextSequence) {
                            pending[header.sequence] = PendingSegment(
                                data = data,
                                durationMs = header.durationMs,
                                init = header.isInitSeg || header.sequence == 0,
                            )
                            completedThisRound += flushPending()
                        }
                    }

                    PART_FORMAT_INITIALIZATION -> {
                        decodeFormatInitialization(payload)?.let { init ->
                            if (init.durationUnits > 0 && init.durationTimescale > 0) {
                                streamDurationMs = init.durationUnits * 1000 / init.durationTimescale
                            }
                        }
                    }

                    PART_STREAM_PROTECTION -> {
                        protectionStatus = decodeStreamProtection(payload) ?: 0
                    }

                    PART_SABR_ERROR -> {
                        val error = decodeSabrError(payload)
                        android.util.Log.w(
                            "SabrStream",
                            "sabr error type=${error?.first} code=${error?.second} " +
                                "resp=${response.size}B parts=$seenTypes",
                        )
                        throw IOException(
                            "YouTube SABR error" +
                                (error?.let { ": ${it.first} (${it.second})" } ?: "")
                        )
                    }

                    PART_SABR_REDIRECT -> {
                        decodeSabrRedirect(payload)?.let { nextUrl = it }
                    }
                }
            }

            if (requestNumber == 1) {
                firstRoundParsed = true
                if (protectionStatus >= 2) {
                    throw IOException("YouTube did not accept this stream.")
                }
            }

            selected = true
            playerTimeMs = completedDurationMs
            if (protectionStatus >= 2) {
                android.util.Log.w(
                    "SabrStream",
                    "round=$requestNumber sps=$protectionStatus " +
                        "bytes=${lock.withLock { contiguousBytes }}",
                )
            }

            if (protectionStatus >= 3) {
                throw IOException("YouTube requires stream attestation.")
            }
            if (completedThisRound == 0 && mediaParts == 0) {
                emptyRounds++
            } else {
                emptyRounds = 0
            }

            val bytes = lock.withLock { contiguousBytes }
            if (sabr.contentLength > 0 && bytes >= sabr.contentLength) break
            if (streamDurationMs > 0 && completedDurationMs >= streamDurationMs - 500) break
            if (emptyRounds >= 4) break
            if (protectionStatus == 2 && completedThisRound == 0) delay(250)
        }

        if (sabr.contentLength > 0) {
            val bytes = lock.withLock { contiguousBytes }
            if (bytes < sabr.contentLength && completedDurationMs <= 0) {
                throw IOException("YouTube sent no audio for this track.")
            }
        }
    }

    private fun flushPending(): Int {
        var written = 0
        while (true) {
            val segment = pending.remove(nextSequence) ?: break
            val out = raf ?: break
            lock.withLock {
                out.seek(out.length())
                out.write(segment.data)
                contiguousBytes = out.length()
                changed.signalAll()
            }
            if (!segment.init) {
                completedMediaSegments++
                completedDurationMs += segment.durationMs
                written++
            }
            nextSequence++
        }
        return written
    }

    private fun buildRequest(playerTimeMs: Long, selected: Boolean): ByteArray {
        val writer = ProtoWriter()
        writer.message(1) {
            int64(28, playerTimeMs)
            float(35, 1f)
            int32(34, 1)
            int32(21, 360)
            int32(40, 1)
            sabr.audioTrackId?.takeIf { it.isNotBlank() }?.let { string(69, it) }
        }
        if (selected) {
            writer.message(2) {
                int32(1, sabr.itag)
                int64(2, sabr.lastModified)
                if (!sabr.xtags.isNullOrBlank()) string(3, sabr.xtags)
            }
        }
        writer.message(16) {
            int32(1, sabr.itag)
            int64(2, sabr.lastModified)
            if (!sabr.xtags.isNullOrBlank()) string(3, sabr.xtags)
        }
        writer.bytes(5, decodeBase64(sabr.ustreamerConfig))
        writer.message(19) {
            message(1) {
                int32(16, 67)
                string(17, sabr.clientVersion)
            }
            bytes(2, decodeBase64Url(sabr.poToken))
        }
        return writer.toByteArray()
    }

    private fun post(url: String, body: ByteArray): ByteArray {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 25_000
            doOutput = true
            setFixedLengthStreamingMode(body.size)
            setRequestProperty("Content-Type", "application/x-protobuf")
            setRequestProperty("Accept", "application/vnd.yt-ump")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/154.0.0.0 Safari/537.36",
            )
        }
        try {
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val data = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) {
                throw IOException("YouTube audio request failed (HTTP $code).")
            }
            return data
        } finally {
            connection.disconnect()
        }
    }

    private fun appendParameter(url: String, name: String, value: String): String {
        val separator = if (url.contains('?')) '&' else '?'
        return "$url$separator$name=$value"
    }

    private fun decodeBase64(value: String): ByteArray = try {
        Base64.decode(value, Base64.DEFAULT)
    } catch (_: Exception) {
        Base64.decode(normalizeBase64(value), Base64.DEFAULT)
    }

    private fun decodeBase64Url(value: String): ByteArray {
        val normalized = normalizeBase64(value)
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return Base64.decode(padded, Base64.DEFAULT)
    }

    private fun normalizeBase64(value: String): String = value
        .replace('-', '+')
        .replace('_', '/')
        .replace('.', '=')

    // ------------------------------------------------------------- UMP parsing

    private inline fun parseUmp(data: ByteArray, handler: (Int, ByteArray) -> Unit) {
        var position = 0
        while (position < data.size) {
            val typeResult = readUmpVarint(data, position)
            if (typeResult.first < 0) break
            position = typeResult.second
            val sizeResult = readUmpVarint(data, position)
            val size = sizeResult.first
            if (size < 0) break
            position = sizeResult.second
            if (size > data.size - position) break
            handler(typeResult.first, data.copyOfRange(position, position + size))
            position += size
        }
    }

    /**
     * UMP uses a length-prefixed variable integer, not protobuf's LEB128.
     * The first byte's top bits say how many bytes follow.
     */
    private fun readUmpVarint(data: ByteArray, start: Int): Pair<Int, Int> {
        if (start >= data.size) return -1 to start
        val first = data[start].toInt() and 0xff
        val length = when {
            first < 128 -> 1
            first < 192 -> 2
            first < 224 -> 3
            first < 240 -> 4
            else -> 5
        }
        if (start + length > data.size) return -1 to start
        val value = when (length) {
            1 -> first
            2 -> (first and 0x3f) + 64 * (data[start + 1].toInt() and 0xff)
            3 -> (first and 0x1f) + 32 * (
                (data[start + 1].toInt() and 0xff) +
                    256 * (data[start + 2].toInt() and 0xff)
                )
            4 -> (first and 0x0f) + 16 * (
                (data[start + 1].toInt() and 0xff) +
                    256 * ((data[start + 2].toInt() and 0xff) +
                        256 * (data[start + 3].toInt() and 0xff))
                )
            else -> (data[start + 1].toInt() and 0xff) or
                ((data[start + 2].toInt() and 0xff) shl 8) or
                ((data[start + 3].toInt() and 0xff) shl 16) or
                ((data[start + 4].toInt() and 0xff) shl 24)
        }
        return value to start + length
    }

    private fun decodeMediaHeader(data: ByteArray): MediaHeaderInfo? {
        val reader = ProtoReader(data)
        var headerId = -1
        var init = false
        var sequence = 0
        var duration = 0L
        var length = 0L
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 1 && wire == 0 -> headerId = reader.varint().toInt()
                field == 8 && wire == 0 -> init = reader.varint() != 0L
                field == 9 && wire == 0 -> sequence = reader.varint().toInt()
                field == 12 && wire == 0 -> duration = reader.varint()
                field == 14 && wire == 0 -> length = reader.varint()
                else -> reader.skip(wire)
            }
        }
        if (headerId < 0) return null
        return MediaHeaderInfo(headerId, init, sequence, duration, length)
    }

    private data class FormatInitialization(val durationUnits: Long, val durationTimescale: Long)

    private fun decodeFormatInitialization(data: ByteArray): FormatInitialization? {
        val reader = ProtoReader(data)
        var units = 0L
        var timescale = 0L
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 9 && wire == 0 -> units = reader.varint()
                field == 10 && wire == 0 -> timescale = reader.varint()
                else -> reader.skip(wire)
            }
        }
        return if (units > 0 && timescale > 0) FormatInitialization(units, timescale) else null
    }

    private fun decodeStreamProtection(data: ByteArray): Int? {
        val reader = ProtoReader(data)
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 0) return reader.varint().toInt()
            reader.skip(wire)
        }
        return null
    }

    private fun decodeSabrError(data: ByteArray): Pair<String, Int>? {
        val reader = ProtoReader(data)
        var type = ""
        var code = 0
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 1 && wire == 2 -> type = reader.string()
                field == 2 && wire == 0 -> code = reader.varint().toInt()
                else -> reader.skip(wire)
            }
        }
        return if (type.isNotBlank() || code != 0) type to code else null
    }

    private fun decodeSabrRedirect(data: ByteArray): String? {
        val reader = ProtoReader(data)
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 2) return reader.string()
            reader.skip(wire)
        }
        return null
    }

    private companion object {
        const val PART_MEDIA_HEADER = 20
        const val PART_MEDIA = 21
        const val PART_MEDIA_END = 22
        const val PART_FORMAT_INITIALIZATION = 42
        const val PART_SABR_REDIRECT = 43
        const val PART_SABR_ERROR = 44
        const val PART_STREAM_PROTECTION = 58
    }
}

/** Minimal protobuf writer, enough for SABR requests. */
internal class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun int32(field: Int, value: Int) {
        tag(field, 0)
        varint(value.toLong())
    }

    fun int64(field: Int, value: Long) {
        tag(field, 0)
        varint(value)
    }

    fun bool(field: Int, value: Boolean) = int32(field, if (value) 1 else 0)

    fun float(field: Int, value: Float) {
        tag(field, 5)
        val bits = java.lang.Float.floatToIntBits(value)
        out.write(bits and 0xff)
        out.write((bits ushr 8) and 0xff)
        out.write((bits ushr 16) and 0xff)
        out.write((bits ushr 24) and 0xff)
    }

    fun string(field: Int, value: String) = bytes(field, value.toByteArray(Charsets.UTF_8))

    fun bytes(field: Int, value: ByteArray) {
        tag(field, 2)
        varint(value.size.toLong())
        out.write(value)
    }

    fun message(field: Int, block: ProtoWriter.() -> Unit) {
        val nested = ProtoWriter()
        nested.block()
        bytes(field, nested.toByteArray())
    }

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wire: Int) = varint(((field shl 3) or wire).toLong())

    private fun varint(raw: Long) {
        var value = raw
        while (value and 0x7fL.inv() != 0L) {
            out.write(((value and 0x7f) or 0x80).toInt())
            value = value ushr 7
        }
        out.write((value and 0x7f).toInt())
    }
}

/** Minimal protobuf reader for the UMP parts decoded above. */
internal class ProtoReader(private val data: ByteArray) {
    private var position = 0

    fun hasMore(): Boolean = position < data.size

    fun varint(): Long {
        var value = 0L
        var shift = 0
        while (position < data.size) {
            val byte = data[position++].toInt() and 0xff
            value = value or ((byte and 0x7f).toLong() shl shift)
            if (byte and 0x80 == 0) return value
            shift += 7
            if (shift > 63) break
        }
        return value
    }

    fun string(): String {
        val length = varint().toInt()
        val end = (position + length).coerceAtMost(data.size)
        val value = String(data, position, end - position, Charsets.UTF_8)
        position = end
        return value
    }

    fun skip(wire: Int) {
        when (wire) {
            0 -> varint()
            1 -> position += 8
            2 -> {
                val length = varint().toInt()
                position = (position + length).coerceAtMost(data.size)
            }

            5 -> position += 4
            else -> throw IOException("Unknown protobuf wire type $wire")
        }
    }
}
