package com.ipod.player.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class YouTubeTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val position: Int,
    val durationMs: Long = 0L,
    val thumbnailUrl: String? = null,
)

data class YouTubePlaylist(
    val id: String,
    val title: String,
    val channelTitle: String,
    val thumbnailUrl: String?,
    val tracks: List<YouTubeTrack>,
)

/**
 * Stores the user's API key and imported playlist metadata on the device.
 * Nothing leaves the phone except requests to the official YouTube Data API.
 */
class YouTubeStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("youtube_music", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString(KEY_API, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_API, value).apply()
        }

    fun loadPlaylists(): List<YouTubePlaylist> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    playlistFromJson(array.optJSONObject(i) ?: continue)?.let(::add)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun savePlaylists(playlists: List<YouTubePlaylist>) {
        val array = JSONArray()
        playlists.forEach { array.put(playlistToJson(it)) }
        prefs.edit().putString(KEY_PLAYLISTS, array.toString()).apply()
    }

    private fun playlistToJson(playlist: YouTubePlaylist): JSONObject = JSONObject().apply {
        put("id", playlist.id)
        put("title", playlist.title)
        put("channel", playlist.channelTitle)
        put("thumbnail", playlist.thumbnailUrl ?: "")
        put("tracks", JSONArray().apply {
            playlist.tracks.forEach { track ->
                put(JSONObject().apply {
                    put("videoId", track.videoId)
                    put("title", track.title)
                    put("artist", track.artist)
                    put("position", track.position)
                    put("duration", track.durationMs)
                    put("thumbnail", track.thumbnailUrl ?: "")
                })
            }
        })
    }

    private fun playlistFromJson(json: JSONObject): YouTubePlaylist? {
        val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
        val tracksJson = json.optJSONArray("tracks") ?: JSONArray()
        val tracks = buildList {
            for (i in 0 until tracksJson.length()) {
                val track = tracksJson.optJSONObject(i) ?: continue
                val videoId = track.optString("videoId").takeIf { it.isNotBlank() } ?: continue
                add(
                    YouTubeTrack(
                        videoId = videoId,
                        title = track.optString("title").ifBlank { "Untitled" },
                        artist = track.optString("artist").ifBlank { "YouTube" },
                        position = track.optInt("position", i),
                        durationMs = track.optLong("duration", 0L),
                        thumbnailUrl = track.optString("thumbnail").takeIf { it.isNotBlank() },
                    )
                )
            }
        }
        return YouTubePlaylist(
            id = id,
            title = json.optString("title").ifBlank { "YouTube Playlist" },
            channelTitle = json.optString("channel"),
            thumbnailUrl = json.optString("thumbnail").takeIf { it.isNotBlank() },
            tracks = tracks,
        )
    }

    private companion object {
        const val KEY_API = "api_key"
        const val KEY_PLAYLISTS = "playlists"
    }
}

open class YouTubeException(message: String) : Exception(message)

/**
 * Google rejected the saved session. Kept separate so the caller can re-read
 * the WebView cookies and retry once before asking the user to sign in again.
 */
class YouTubeAuthException(message: String) : YouTubeException(message)

/**
 * Minimal client for the official YouTube Data API v3 (no OAuth).
 * It can read public and unlisted playlists with an API key.
 */
object YouTubeMusicApi {

    private const val BASE = "https://www.googleapis.com/youtube/v3"
    private const val MAX_TRACKS = 1000

    suspend fun fetchPlaylist(
        context: Context,
        playlistId: String,
        apiKey: String,
    ): YouTubePlaylist = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val headers = androidKeyHeaders(appContext)
        val encodedId = URLEncoder.encode(playlistId, "UTF-8")
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")

        val meta = try {
            getJson(
                "$BASE/playlists?part=snippet,contentDetails&maxResults=1" +
                    "&id=$encodedId&key=$encodedKey",
                headers,
            )
        } catch (e: YouTubeException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw YouTubeException("YouTube took too long to respond. Check your connection and try again.")
        } catch (e: IOException) {
            throw YouTubeException("Can't reach YouTube. Check your internet connection.")
        }

        val metaItems = meta.optJSONArray("items")
        if (metaItems == null || metaItems.length() == 0) {
            throw YouTubeException("Playlist not found. It must be public or unlisted.")
        }
        val metaItem = metaItems.getJSONObject(0)
        val snippet = metaItem.optJSONObject("snippet")
        val title = snippet?.optString("title").orEmpty().ifBlank { "YouTube Playlist" }
        val channel = snippet?.optString("channelTitle").orEmpty()
        val thumbnail = thumbnailUrl(snippet)

        val tracks = ArrayList<YouTubeTrack>()
        var pageToken: String? = null
        var page = 0

        while (page < 20 && tracks.size < MAX_TRACKS) {
            val token = pageToken?.let { "&pageToken=${URLEncoder.encode(it, "UTF-8")}" } ?: ""
            val pageJson = try {
                getJson(
                    "$BASE/playlistItems?part=snippet,contentDetails&maxResults=50" +
                        "&playlistId=$encodedId&key=$encodedKey$token",
                    headers,
                )
            } catch (e: YouTubeException) {
                throw e
            } catch (e: SocketTimeoutException) {
                throw YouTubeException("YouTube took too long to respond. Check your connection and try again.")
            } catch (e: IOException) {
                throw YouTubeException("Can't reach YouTube. Check your internet connection.")
            }

            val items = pageJson.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val itemSnippet = item.optJSONObject("snippet") ?: continue
                val itemTitle = itemSnippet.optString("title").orEmpty()
                if (itemTitle == "Private video" || itemTitle == "Deleted video") continue

                val videoId = itemSnippet.optJSONObject("resourceId")
                    ?.optString("videoId")
                    .orEmpty()
                    .ifBlank {
                        item.optJSONObject("contentDetails")?.optString("videoId").orEmpty()
                    }
                if (videoId.isBlank()) continue

                val artist = itemSnippet.optString("videoOwnerChannelTitle")
                    .ifBlank { itemSnippet.optString("channelTitle") }
                    .ifBlank { channel }
                    .ifBlank { "YouTube" }

                tracks += YouTubeTrack(
                    videoId = videoId,
                    title = itemTitle.ifBlank { "Untitled" },
                    artist = artist,
                    position = tracks.size,
                    thumbnailUrl = thumbnailUrl(itemSnippet),
                )
                if (tracks.size >= MAX_TRACKS) break
            }

            pageToken = pageJson.optString("nextPageToken").takeIf { it.isNotBlank() }
            if (pageToken == null) break
            page++
        }

        if (tracks.isEmpty()) {
            throw YouTubeException("No playable videos found. The playlist may be empty or private.")
        }

        YouTubePlaylist(
            id = playlistId,
            title = title,
            channelTitle = channel,
            thumbnailUrl = thumbnail,
            tracks = tracks,
        )
    }

    /** Accepts a YouTube/YouTube Music playlist URL, a `list=` value, or a raw playlist ID. */
    fun parsePlaylistId(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null

        val idPattern = Regex("^[A-Za-z0-9_-]{10,64}$")
        val direct = text.removePrefix("list=").trim()
        if (direct.matches(idPattern)) return direct

        // Also accept shared text that contains the URL among other words.
        val url = Regex("https?://\\S+").find(text)?.value ?: text
        val fromUrl = runCatching { Uri.parse(url).getQueryParameter("list") }.getOrNull()
        return fromUrl?.takeIf { it.matches(idPattern) }
    }

    fun playlistUrl(playlistId: String): String =
        "https://music.youtube.com/playlist?list=${Uri.encode(playlistId)}"

    fun trackUrl(videoId: String, playlistId: String): String =
        "https://music.youtube.com/watch?v=${Uri.encode(videoId)}&list=${Uri.encode(playlistId)}"

    private fun getJson(url: String, headers: Map<String, String>): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()
            if (code !in 200..299) {
                throw YouTubeException(friendlyError(code, body))
            }
            return try {
                JSONObject(body)
            } catch (_: Exception) {
                throw YouTubeException("Unexpected response from YouTube. Try again.")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun friendlyError(code: Int, body: String): String {
        val error = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull()
        val message = error?.optString("message").orEmpty()
        val reason = error?.optJSONArray("errors")
            ?.optJSONObject(0)
            ?.optString("reason")
            .orEmpty()

        return when {
            reason == "keyInvalid" ||
                message.contains("API key not valid", ignoreCase = true) ->
                "API key not valid. Open Settings → YouTube Music to check it."

            reason == "quotaExceeded" || reason == "dailyLimitExceeded" ->
                "YouTube API quota exceeded. Try again later or use another API key."

            message.contains("blocked", ignoreCase = true) ||
                message.contains("restricted", ignoreCase = true) ->
                "This API key can't be used from this app. Check its Android restrictions, " +
                    "or remove the application restriction in Google Cloud."

            code == 403 ->
                "YouTube denied access. The playlist must be public or unlisted, and the YouTube Data API v3 must be enabled for the key."

            code == 404 ->
                "Playlist not found. Check the link and make sure it is public or unlisted."

            code == 400 ->
                message.ifBlank { "YouTube rejected the request. Check the playlist link and API key." }

            else ->
                message.ifBlank { "YouTube request failed (HTTP $code)." }
        }
    }

    private fun thumbnailUrl(snippet: JSONObject?): String? {
        val thumbnails = snippet?.optJSONObject("thumbnails") ?: return null
        for (key in listOf("medium", "high", "default")) {
            val url = thumbnails.optJSONObject(key)?.optString("url").orEmpty()
            if (url.isNotBlank()) return url
        }
        return null
    }

    /**
     * Allows keys restricted to Android apps. The headers are harmless for
     * unrestricted keys. The certificate must match the installed build.
     */
    private fun androidKeyHeaders(context: Context): Map<String, String> {
        val cert = signingCertificateSha1(context) ?: return emptyMap()
        return mapOf(
            "X-Android-Package" to context.packageName,
            "X-Android-Cert" to cert,
        )
    }

    @Suppress("DEPRECATION")
    private fun signingCertificateSha1(context: Context): String? {
        return try {
            val info = if (Build.VERSION.SDK_INT >= 28) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                )
            } else {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNATURES,
                )
            }
            val signatures = if (Build.VERSION.SDK_INT >= 28) {
                info.signingInfo?.apkContentsSigners
            } else {
                info.signatures
            }
            val cert = signatures?.firstOrNull() ?: return null
            MessageDigest.getInstance("SHA-1")
                .digest(cert.toByteArray())
                .joinToString("") { "%02X".format(it) }
        } catch (_: Exception) {
            null
        }
    }
}
