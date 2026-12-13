package com.ipod.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A playable audio stream resolved from YouTube Music. */
data class RemoteAudio(
    val url: String,
    val durationMs: Long,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    /** Set when the track must be fetched through the SABR endpoint. */
    val sabr: SabrAudio? = null,
)

/**
 * Guest YouTube Music client.
 *
 * Search uses the public YouTube Music web client. Playback resolves a direct
 * audio stream with the VISIONOS InnerTube client, which works without an
 * account or a proof-of-origin token once the session has been primed with
 * cookies and a visitor id.
 *
 * This deliberately does not download or cache YouTube audio; the URL is handed
 * to the normal MediaPlayer pipeline and is refreshed for every track.
 */
object YouTubeStreamClient {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/154.0.0.0 Safari/537.36"
    private const val VISION_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/26.0 Safari/605.1.15"

    private const val VISION_CLIENT = "VISIONOS"
    private const val VISION_VERSION = "1.02"
    private const val VISION_CLIENT_ID = "101"

    private const val DEFAULT_WEB_VERSION = "1.20261208.11.00"
    private const val DEFAULT_WEB_KEY = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
    private const val SONGS_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"

    private const val YTMUSIC_CLIENT_NAME = "67"
    private const val YTMUSIC_OSNAME = "Windows"
    private const val YTMUSIC_OSVERSION = "10.0"

    private val cookies = linkedMapOf(
        "PREF" to "hl=en&tz=UTC",
        "SOCS" to "CAI",
    )
    private var visitorData = ""
    private var primed = false
    private var webVersion = DEFAULT_WEB_VERSION
    private var webKey = DEFAULT_WEB_KEY
    private var webConfigLoaded = false
    private val lock = Any()

    /** Search YouTube Music songs. Public results only, no account needed. */
    suspend fun search(query: String): List<YouTubeTrack> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        ensureWebConfig()

        val body = JSONObject().apply {
            put(
                "context",
                JSONObject().apply {
                    put(
                        "client",
                        JSONObject().apply {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", webVersion)
                            put("hl", "en")
                            put("gl", "US")
                            put("userAgent", BROWSER_UA)
                        },
                    )
                },
            )
            put("query", clean)
            put("params", SONGS_FILTER)
        }

        val (code, text) = postJson(
            "https://music.youtube.com/youtubei/v1/search?key=$webKey&prettyPrint=false",
            body,
            mapOf(
                "User-Agent" to BROWSER_UA,
                "X-YouTube-Client-Name" to "67",
                "X-YouTube-Client-Version" to webVersion,
                "Origin" to "https://music.youtube.com",
                "Referer" to "https://music.youtube.com/",
                "Accept-Language" to "en-US,en;q=0.9",
            ),
        )
        if (code !in 200..299) {
            throw YouTubeException("YouTube Music search failed (HTTP $code).")
        }

        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw YouTubeException("Unexpected response from YouTube Music. Try again.")
        }
        parseSearchResults(root)
    }

    /** Resolve a fresh, playable audio stream for a YouTube video id. */
    suspend fun resolve(videoId: String, forceDirect: Boolean = false): RemoteAudio =
        withContext(Dispatchers.IO) {
        val id = videoId.trim()
        if (id.isEmpty()) throw YouTubeException("Missing YouTube track id.")

        synchronized(lock) {
            if (!primed) prime(id)
        }

        // The Music client needs a proof-of-origin token and the player's
        // signature timestamp, both produced by the hidden page. This is the
        // preferred path because it keeps working when direct URLs are locked.
        if (!forceDirect && YouTubeWeb.isAttached() && YouTubeWeb.supportsSabr()) {
            try {
                return@withContext playSabr(id)
            } catch (unplayable: Unplayable) {
                throw YouTubeException(unplayable.message ?: "This track can't be played.")
            } catch (failure: Exception) {
                Diag.w(
                    "YouTubeStream",
                    "SABR path unavailable: ${failure.javaClass.simpleName}: ${failure.message}",
                )
                // Fall through to the direct-URL client below.
            }
        }

        try {
            play(id)
        } catch (_: BotCheck) {
            synchronized(lock) {
                primed = false
                prime(id)
            }
            try {
                play(id)
            } catch (_: BotCheck) {
                throw YouTubeException(
                    "YouTube is asking for verification for this track. " +
                        "Try again later, or open it in the YouTube Music app."
                )
            }
        }
    }

    // ---------------------------------------------------------------- search

    private fun parseSearchResults(root: JSONObject): List<YouTubeTrack> {
        val items = ArrayList<JSONObject>()
        collectSearchItems(root, items)

        val seen = HashSet<String>()
        val tracks = ArrayList<YouTubeTrack>()
        for (item in items) {
            val videoId = findVideoId(item) ?: continue
            if (!seen.add(videoId)) continue

            val title = columnText(item, 0).ifBlank { "Untitled" }
            val meta = columnText(item, 1)
            val artist = meta.split("\u2022")
                .firstOrNull()
                ?.trim()
                .orEmpty()
                .ifBlank { "YouTube Music" }

            tracks += YouTubeTrack(
                videoId = videoId,
                title = title,
                artist = artist,
                position = tracks.size,
                durationMs = parseDurationMs(meta),
                thumbnailUrl = searchThumbnail(item),
            )
            if (tracks.size >= 40) break
        }
        return tracks
    }

    private fun collectSearchItems(value: Any?, out: MutableList<JSONObject>) {
        when (value) {
            is JSONObject -> {
                value.optJSONObject("musicResponsiveListItemRenderer")?.let(out::add)
                for (key in value.keys()) collectSearchItems(value.opt(key), out)
            }

            is JSONArray -> {
                for (i in 0 until value.length()) collectSearchItems(value.opt(i), out)
            }
        }
    }

    private fun findVideoId(value: Any?): String? {
        when (value) {
            is JSONObject -> {
                value.optJSONObject("watchEndpoint")
                    ?.optString("videoId")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
                for (key in value.keys()) {
                    findVideoId(value.opt(key))?.let { return it }
                }
            }

            is JSONArray -> {
                for (i in 0 until value.length()) {
                    findVideoId(value.opt(i))?.let { return it }
                }
            }
        }
        return null
    }

    private fun columnText(item: JSONObject, index: Int): String {
        val column = item.optJSONArray("flexColumns")?.optJSONObject(index) ?: return ""
        val renderer = column.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?: return ""
        val runs = renderer.optJSONObject("text")?.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
    }

    private fun searchThumbnail(item: JSONObject): String? {
        val thumbs = item.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: return null
        var best: String? = null
        for (i in 0 until thumbs.length()) {
            val url = thumbs.optJSONObject(i)?.optString("url").orEmpty()
            if (url.isNotBlank()) best = url
        }
        return best
    }

    private fun parseDurationMs(text: String): Long {
        val match = Regex("""(?:\d{1,2}:)?\d{1,2}:\d{2}""").find(text) ?: return 0L
        val parts = match.value.split(":").mapNotNull { it.toLongOrNull() }
        if (parts.isEmpty()) return 0L
        var seconds = 0L
        for (part in parts) seconds = seconds * 60 + part
        return seconds * 1000L
    }

    // -------------------------------------------------------------- playback

    private fun play(videoId: String): RemoteAudio {
        val body = JSONObject().apply {
            put(
                "context",
                JSONObject().apply {
                    put(
                        "client",
                        JSONObject().apply {
                            put("clientName", VISION_CLIENT)
                            put("clientVersion", VISION_VERSION)
                            put("deviceMake", "Apple")
                            put("deviceModel", "RealityDevice17,1")
                            put("userAgent", VISION_UA)
                            put("osName", "visionOS")
                            put("osVersion", "26.5.23O471")
                            put("hl", "en")
                            put("timeZone", "UTC")
                            put("utcOffsetMinutes", 0)
                        },
                    )
                },
            )
            put("videoId", videoId)
            put(
                "playbackContext",
                JSONObject().apply {
                    put(
                        "contentPlaybackContext",
                        JSONObject().apply { put("html5Preference", "HTML5_PREF_WANTS") },
                    )
                },
            )
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val (code, text) = postJson(
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            body,
            mapOf(
                "User-Agent" to VISION_UA,
                "X-Youtube-Client-Name" to VISION_CLIENT_ID,
                "X-Youtube-Client-Version" to VISION_VERSION,
                "X-Goog-Visitor-Id" to visitorData,
                "Origin" to "https://www.youtube.com",
                "Accept-Language" to "en-US,en;q=0.9",
            ),
        )
        if (code == 403 || code == 429) throw BotCheck()
        if (code !in 200..299) {
            throw YouTubeException("YouTube playback request failed (HTTP $code).")
        }

        val json = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw YouTubeException("Unexpected response from YouTube. Try again.")
        }

        val status = json.optJSONObject("playabilityStatus")
        val state = status?.optString("status").orEmpty()
        val reason = status?.optString("reason").orEmpty()
        if (state != "OK") {
            if (state == "LOGIN_REQUIRED" ||
                reason.contains("not a bot", ignoreCase = true) ||
                reason.contains("sign in", ignoreCase = true)
            ) {
                throw BotCheck()
            }
            throw YouTubeException(friendlyPlaybackError(state, reason))
        }

        val streaming = json.optJSONObject("streamingData")
            ?: throw YouTubeException("YouTube did not return an audio stream for this track.")
        val formats = streaming.optJSONArray("adaptiveFormats")
            ?: streaming.optJSONArray("formats")
            ?: JSONArray()

        val audio = ArrayList<JSONObject>()
        for (i in 0 until formats.length()) {
            val format = formats.optJSONObject(i) ?: continue
            if (format.optString("mimeType").startsWith("audio/")) audio += format
        }
        if (audio.isEmpty()) {
            throw YouTubeException("YouTube did not offer an audio stream for this track.")
        }

        val direct = audio.filter { it.optString("url").isNotBlank() }
        if (direct.isEmpty()) {
            throw YouTubeException(
                "YouTube returned a protected audio stream for this track. " +
                    "Open it in the YouTube Music app instead."
            )
        }

        val chosen = listOf(140, 251, 250, 249, 139)
            .firstNotNullOfOrNull { itag -> direct.firstOrNull { it.optInt("itag") == itag } }
            ?: direct.maxBy { it.optInt("bitrate") }

        val details = json.optJSONObject("videoDetails")
        val title = details?.optString("title").orEmpty().ifBlank { "YouTube Music" }
        val artist = details?.optString("author").orEmpty().ifBlank { "YouTube Music" }
        val lengthMs = details?.optString("lengthSeconds")
            ?.toLongOrNull()
            ?.times(1000L)
            ?: chosen.optString("approxDurationMs").toLongOrNull()
            ?: 0L

        val thumbnails = details?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        var thumbnail: String? = null
        if (thumbnails != null) {
            for (i in 0 until thumbnails.length()) {
                val url = thumbnails.optJSONObject(i)?.optString("url").orEmpty()
                if (url.isNotBlank()) thumbnail = url
            }
        }
        if (thumbnail == null) {
            thumbnail = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        }

        return RemoteAudio(
            url = chosen.optString("url"),
            durationMs = lengthMs,
            title = title,
            artist = artist,
            thumbnailUrl = thumbnail,
        )
    }

    /**
     * YTMUSIC + poToken path. The Music web client answers with SABR-only
     * formats, so the returned [RemoteAudio] carries a [SabrAudio] that the
     * player fetches through the streaming endpoint.
     */
    private suspend fun playSabr(videoId: String): RemoteAudio {
        ensureWebConfig()
        Diag.i("YouTubeStream", "SABR video=$videoId")
        val poToken = YouTubeWeb.mintPoToken(videoId)
        val signatureTimestamp = YouTubeWeb.ensurePlayerScript()
        val version = webVersion

        val body = JSONObject().apply {
            put(
                "context",
                JSONObject().apply {
                    put(
                        "client",
                        JSONObject().apply {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", version)
                            put("hl", "en")
                            put("gl", "US")
                            put("userAgent", BROWSER_UA)
                            put("visitorData", visitorData)
                            put("timeZone", "UTC")
                            put("utcOffsetMinutes", 0)
                            put("osName", YTMUSIC_OSNAME)
                            put("osVersion", YTMUSIC_OSVERSION)
                            put("screenDensityFloat", 1)
                            put("screenHeightPoints", 1440)
                            put("screenPixelDensity", 1)
                            put("screenWidthPoints", 2560)
                        },
                    )
                },
            )
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            put("isAudioOnly", true)
            put(
                "playbackContext",
                JSONObject().apply {
                    put(
                        "contentPlaybackContext",
                        JSONObject().apply {
                            put("vis", 0)
                            put("splay", false)
                            put("lactMilliseconds", "-1")
                            put("signatureTimestamp", signatureTimestamp)
                        },
                    )
                },
            )
            put(
                "serviceIntegrityDimensions",
                JSONObject().apply { put("poToken", poToken) },
            )
        }

        val (code, text) = postJson(
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false&alt=json",
            body,
            mapOf(
                "User-Agent" to BROWSER_UA,
                "X-YouTube-Client-Name" to YTMUSIC_CLIENT_NAME,
                "X-YouTube-Client-Version" to version,
                "X-Goog-Visitor-Id" to URLEncoder.encode(visitorData, "UTF-8"),
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/",
                "Accept-Language" to "en-US,en;q=0.9",
            ),
        )
        if (code !in 200..299) throw SabrUnavailable()

        val json = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw SabrUnavailable()
        }

        val status = json.optJSONObject("playabilityStatus")
        val state = status?.optString("status").orEmpty()
        if (state != "OK") {
            throw Unplayable(
                friendlyPlaybackError(state, status?.optString("reason").orEmpty())
            )
        }

        val streaming = json.optJSONObject("streamingData") ?: throw SabrUnavailable()
        val serverUrl = streaming.optString("serverAbrStreamingUrl")
        if (serverUrl.isBlank()) throw SabrUnavailable()

        val ustreamer = json.optJSONObject("playerConfig")
            ?.optJSONObject("mediaCommonConfig")
            ?.optJSONObject("mediaUstreamerRequestConfig")
            ?.optString("videoPlaybackUstreamerConfig")
            .orEmpty()
        if (ustreamer.isBlank()) throw SabrUnavailable()

        val formats = streaming.optJSONArray("adaptiveFormats") ?: JSONArray()
        val audio = ArrayList<JSONObject>()
        for (i in 0 until formats.length()) {
            val format = formats.optJSONObject(i) ?: continue
            if (format.optString("mimeType").startsWith("audio/")) audio += format
        }
        val playable = audio.filter { it.optLong("contentLength") > 0 }
        if (playable.isEmpty()) throw SabrUnavailable()
        val chosen = listOf(140, 251, 250, 249, 139)
            .firstNotNullOfOrNull { itag -> playable.firstOrNull { it.optInt("itag") == itag } }
            ?: playable.maxBy { it.optLong("bitrate") }

        val details = json.optJSONObject("videoDetails")
        val title = details?.optString("title").orEmpty().ifBlank { "YouTube Music" }
        val artist = details?.optString("author").orEmpty().ifBlank { "YouTube Music" }
        val lengthMs = details?.optString("lengthSeconds")
            ?.toLongOrNull()
            ?.times(1000L)
            ?: chosen.optString("approxDurationMs").toLongOrNull()
            ?: 0L

        val thumbnails = details?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        var thumbnail: String? = null
        if (thumbnails != null) {
            for (i in 0 until thumbnails.length()) {
                val url = thumbnails.optJSONObject(i)?.optString("url").orEmpty()
                if (url.isNotBlank()) thumbnail = url
            }
        }
        if (thumbnail == null) {
            thumbnail = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        }

        val playableUrl = try {
            YouTubeWeb.decipher(serverUrl)
        } catch (_: Exception) {
            throw SabrUnavailable()
        }

        val sabr = SabrAudio(
            serverUrl = playableUrl,
            ustreamerConfig = ustreamer,
            itag = chosen.optInt("itag"),
            lastModified = chosen.optString("lastModified").toLongOrNull() ?: 0L,
            xtags = chosen.optString("xtags").takeIf { it.isNotBlank() },
            contentLength = chosen.optLong("contentLength"),
            durationMs = chosen.optString("approxDurationMs").toLongOrNull() ?: 0L,
            clientVersion = version,
            poToken = poToken,
            audioTrackId = chosen.optJSONObject("audioTrack")
                ?.optString("id")
                ?.takeIf { it.isNotBlank() },
        )

        return RemoteAudio(
            url = playableUrl,
            durationMs = lengthMs,
            title = title,
            artist = artist,
            thumbnailUrl = thumbnail,
            sabr = sabr,
        ).also {
            Diag.i(
                "YouTubeStream",
                "SABR ready itag=${sabr.itag} bytes=${sabr.contentLength} " +
                    "token=${poToken.length} cfg=${ustreamer.length}",
            )
        }
    }

    private fun friendlyPlaybackError(state: String, reason: String): String {
        val text = reason.ifBlank { state }
        return when {
            text.contains("age", ignoreCase = true) ->
                "This track has an age restriction. Open it in the YouTube Music app."

            text.contains("region", ignoreCase = true) ||
                text.contains("country", ignoreCase = true) ->
                "This track isn't available in your region."

            text.contains("private", ignoreCase = true) ->
                "This track is private or was removed."

            text.contains("unavailable", ignoreCase = true) ->
                "This track is unavailable. It may have been removed."

            else -> "YouTube can't play this track: $text"
        }
    }

    // --------------------------------------------------------------- session

    private fun prime(videoId: String) {
        // The watch page seeds the visitor cookies and visitor id that the
        // VISIONOS player request expects. It also warms the session so the
        // player endpoint does not answer with a bot check.
        val watch = "https://www.youtube.com/watch?v=$videoId&bpctr=9999999999&has_verified=1"
        val (code, body) = get(
            watch,
            mapOf(
                "User-Agent" to BROWSER_UA,
                "Accept-Language" to "en-us,en;q=0.5",
            ),
        )
        if (code in 200..299) {
            val match = Regex("\"visitorData\"\\s*:\\s*\"([^\"]+)\"").find(body)
            if (match != null) {
                visitorData = unescapeJson(match.groupValues[1])
            }
        }
        // Even if the watch page failed, try the player once; cookies collected
        // by other requests are often enough.
        primed = true
    }

    private fun ensureWebConfig() {
        if (webConfigLoaded) return
        val (code, html) = get(
            "https://music.youtube.com/",
            mapOf(
                "User-Agent" to BROWSER_UA,
                "Accept-Language" to "en-US,en;q=0.9",
            ),
        )
        if (code in 200..299) {
            Regex("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"")
                .find(html)
                ?.groupValues
                ?.getOrNull(1)
                ?.let { if (it.isNotBlank()) webVersion = it }
            Regex("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([^\"]+)\"")
                .find(html)
                ?.groupValues
                ?.getOrNull(1)
                ?.let { if (it.isNotBlank()) webKey = it }
        }
        webConfigLoaded = true
    }

    // ------------------------------------------------------------------ http

    private fun get(url: String, headers: Map<String, String>): Pair<Int, String> =
        request("GET", url, null, headers)

    private fun postJson(
        url: String,
        body: JSONObject,
        headers: Map<String, String>,
    ): Pair<Int, String> = request("POST", url, body.toString(), headers)

    private fun request(
        method: String,
        url: String,
        body: String?,
        headers: Map<String, String>,
    ): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 25_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "*/*")
            cookieHeader()?.let { setRequestProperty("Cookie", it) }
            headers.forEach { (name, value) ->
                if (value.isNotEmpty()) setRequestProperty(name, value)
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            readCookies(connection)
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to text
        } finally {
            connection.disconnect()
        }
    }

    private fun cookieHeader(): String? {
        if (cookies.isEmpty()) return null
        return cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun readCookies(connection: HttpURLConnection) {
        val fields = connection.headerFields ?: return
        for ((name, values) in fields) {
            if (!name.equals("Set-Cookie", ignoreCase = true)) continue
            values?.forEach { header ->
                val pair = header.substringBefore(';').trim()
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val key = pair.substring(0, eq).trim()
                    val value = pair.substring(eq + 1).trim()
                    if (key.isNotEmpty()) cookies[key] = value
                }
            }
        }
    }

    private fun unescapeJson(value: String): String = value
        .replace("\\u003d", "=")
        .replace("\\u0026", "&")
        .replace("\\/", "/")

    private class BotCheck : Exception()

    /** The SABR path could not be used; the direct-URL path may still work. */
    private class SabrUnavailable : Exception()

    /** YouTube itself says this track cannot be played at all. */
    private class Unplayable(message: String) : Exception(message)
}
