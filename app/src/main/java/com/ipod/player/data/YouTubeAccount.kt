package com.ipod.player.data

import android.content.Context
import android.webkit.CookieManager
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

/**
 * The user's own YouTube Music library, read through the same private web
 * endpoints the Music site uses. The session is the Google cookie captured by
 * the in-app sign-in page. Cookies stay in this app's private storage and are
 * only ever sent to `music.youtube.com`.
 */
object YouTubeAccount {

    private const val PREFS = "youtube_account"
    private const val KEY_COOKIES = "cookies"
    private const val KEY_EXPIRED = "expired"
    private const val BROWSE_URL =
        "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false&alt=json" +
            "&key=AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
    private const val LIKED_PLAYLISTS = "FEmusic_liked_playlists"
    private const val MAX_PAGES = 20
    private const val MAX_TRACKS = 2000
    private const val CLIENT_NAME = "67"
    // YouTube Music accepts a dated WEB_REMIX client version. Use today's
    // date if the home page did not expose its own version, so an old
    // fallback never makes the API look signed out.
    private fun defaultVersion(): String =
        "1." + java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
            .format(java.util.Date()) + ".01.00"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/154.0.0.0 Safari/537.36"

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isSignedIn(context: Context): Boolean =
        !isExpired(context) && hasSession(cookieHeader(context))

    /**
     * True when the saved cookies are still there but Google has rejected them.
     * Keeping them means a transient rejection never destroys the login; the
     * user just signs in again (or the next request succeeds and clears this).
     */
    fun isExpired(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EXPIRED, false) &&
            hasSession(cookieHeader(context))

    /**
     * A real Google web session has LOGIN_INFO plus at least one SAPISID
     * variant. Google leaves rotated SAPISID cookies behind after a session
     * ends, but clears LOGIN_INFO, so checking cookies alone can treat a dead
     * session as signed in.
     */
    fun hasSession(cookies: String): Boolean =
        cookieValue(cookies, "LOGIN_INFO") != null &&
            (cookieValue(cookies, "SAPISID") != null ||
                cookieValue(cookies, "__Secure-1PAPISID") != null ||
                cookieValue(cookies, "__Secure-3PAPISID") != null)

    /** True when cookies for a Google account are still stored, expired or not. */
    fun hasSavedSession(context: Context): Boolean = hasSession(cookieHeader(context))

    fun markExpired(context: Context) {
        prefs(context).edit().putBoolean(KEY_EXPIRED, true).commit()
        Diag.w("YouTubeAccount", "saved session rejected; marked expired")
    }

    fun clearExpired(context: Context) {
        prefs(context).edit().remove(KEY_EXPIRED).commit()
    }

    fun saveCookies(context: Context, cookies: String) {
        // commit() writes the session to disk immediately so it is already
        // durable if Android replaces the process for an update right after.
        prefs(context).edit()
            .putString(KEY_COOKIES, cookies)
            .remove(KEY_EXPIRED)
            .commit()
        Diag.i("YouTubeAccount", "session saved (${cookies.length} chars)")
    }

    /**
     * Keeps the saved cookie header and the WebView cookie jar in sync on
     * launch. An in-place update keeps both, but if either copy is missing
     * (for example after a WebView reset or an interrupted write), restore it
     * from the other so the Google session does not ask for a new login.
     */
    fun syncSessionOnStartup(context: Context) {
        val saved = cookieHeader(context)
        val fresh = harvestCookies()
        when {
            hasSession(saved) && !hasSession(fresh) -> {
                restoreCookiesToWebView(saved)
                runCatching { CookieManager.getInstance().flush() }
                Diag.i("YouTubeAccount", "restored WebView cookies from saved session")
            }

            !hasSession(saved) && hasSession(fresh) -> {
                prefs(context).edit()
                    .putString(KEY_COOKIES, fresh)
                    .remove(KEY_EXPIRED)
                    .commit()
                runCatching { CookieManager.getInstance().flush() }
                Diag.i("YouTubeAccount", "restored saved session from WebView")
            }
        }
    }

    private fun restoreCookiesToWebView(cookies: String) {
        runCatching {
            val manager = CookieManager.getInstance()
            val urls = listOf(
                "https://music.youtube.com",
                "https://www.youtube.com",
            )
            for (part in cookies.split(';')) {
                val cookie = part.trim()
                if (!cookie.contains('=')) continue
                val name = cookie.substringBefore('=')
                if (name.isBlank()) continue
                for (url in urls) {
                    manager.setCookie(url, "$cookie; Path=/; Secure")
                }
            }
        }
    }

    /**
     * Re-reads the cookies the sign-in WebView still holds. Google rotates
     * cookies over time, so a fresh set can rescue a request that was rejected
     * with an older copy. Returns true when the saved set actually changed.
     */
    fun refreshFromWebView(context: Context): Boolean {
        val fresh = harvestCookies()
        if (!hasSession(fresh)) return false
        if (fresh == cookieHeader(context)) return false
        saveCookies(context, fresh)
        Diag.i("YouTubeAccount", "session refreshed from WebView")
        return true
    }

    /**
     * Makes the saved session durable right before handing over to Android's
     * installer. An in-place update keeps all app data, but the process is
     * killed during install, so sync the cookies from the WebView, flush its
     * cookie jar and commit our own prefs now.
     */
    fun flushForUpdate(context: Context) {
        runCatching {
            refreshFromWebView(context)
            CookieManager.getInstance().flush()
        }
        runCatching {
            prefs(context).edit().commit()
        }
    }

    /**
     * Collects the cookies Google set in the sign-in page. HttpOnly cookies
     * such as the session ids are included, and distinct cookie names are kept
     * once so the request header stays small.
     */
    fun harvestCookies(): String {
        val manager = CookieManager.getInstance()
        val seen = LinkedHashMap<String, String>()
        // Only the cookies a browser would send to YouTube, not the Google
        // account cookies from google.com, which do not belong in a request
        // to music.youtube.com and can interfere with its session handling.
        for (url in listOf(
            "https://music.youtube.com",
            "https://www.youtube.com",
        )) {
            val raw = runCatching { manager.getCookie(url) }.getOrNull().orEmpty()
            for (part in raw.split(';')) {
                val cookie = part.trim()
                val name = cookie.substringBefore('=')
                if (name.isNotBlank() && !seen.containsKey(name)) {
                    seen[name] = cookie
                }
            }
        }
        return seen.values.joinToString("; ")
    }

    fun signOut(context: Context) {
        prefs(context).edit().remove(KEY_COOKIES).remove(KEY_EXPIRED).commit()
        runCatching {
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
        Diag.i("YouTubeAccount", "signed out")
    }

    private fun cookieHeader(context: Context): String =
        prefs(context).getString(KEY_COOKIES, "").orEmpty()

    /**
     * Runs a library request with the saved session. If Google rejects it
     * (for example after rotating the session cookies in the WebView), the
     * cookies are re-read from the WebView and the request is tried once
     * more with the fresh set before the rejection is reported. A single
     * rejection never deletes the saved session.
     */
    private suspend fun <T> withFreshSession(
        context: Context,
        block: (cookies: String, config: WebConfig) -> T,
    ): T = withContext(Dispatchers.IO) {
        var cookies = requireCookies(context)
        var config = loadWebConfig(cookies)
        val result = try {
            block(cookies, config)
        } catch (e: YouTubeAuthException) {
            val fresh = harvestCookies()
            if (!hasSession(fresh) || fresh == cookies) throw e
            saveCookies(context, fresh)
            cookies = fresh
            config = loadWebConfig(cookies)
            Diag.i("YouTubeAccount", "retrying with fresh WebView cookies")
            block(cookies, config)
        }
        clearExpired(context)
        result
    }

    /** Playlists from the signed-in account's library (tracks are fetched later). */
    suspend fun libraryPlaylists(context: Context): List<YouTubePlaylist> =
        withFreshSession(context) { cookies, config ->
            loadLibrary(cookies, config)
        }

    private fun loadLibrary(cookies: String, config: WebConfig): List<YouTubePlaylist> {
        val playlists = LinkedHashMap<String, YouTubePlaylist>()
        val seenTokens = HashSet<String>()
        var page = browse(config, cookies, JSONObject().put("browseId", LIKED_PLAYLISTS))
        var pages = 0
        while (pages < MAX_PAGES) {
            val before = playlists.size
            collectPlaylistCards(page, playlists)
            if (pages == 0) {
                Diag.i(
                    "YouTubeAccount",
                    "library response: signed_in=${signedInFlag(page)} " +
                        "client=${config.version} bytes=${page.toString().length}",
                )
                if (playlists.isEmpty() && signedInFlag(page) == "0") {
                    Diag.w(
                        "YouTubeAccount",
                        "library rejected: signed_in=0 " +
                            "cookies=${cookieNames(cookies)} " +
                            "body=${page.toString().replace('\n', ' ').take(240)}",
                    )
                    throw YouTubeAuthException(
                        "Google did not accept the saved session. " +
                            "Try Refresh again, or sign in again."
                    )
                }
            }
            if (playlists.size == before) break
            val token = findContinuation(page) ?: break
            if (!seenTokens.add(token)) break
            page = browse(config, cookies, JSONObject().put("continuation", token))
            pages++
        }
        Diag.i(
            "YouTubeAccount",
            "library playlists=${playlists.size} pages=${pages + 1}",
        )
        return playlists.values.toList()
    }

    /** All tracks in one playlist, following continuations. */
    suspend fun playlistTracks(context: Context, playlistId: String): List<YouTubeTrack> =
        withFreshSession(context) { cookies, config ->
            loadPlaylist(cookies, config, playlistId)
        }

    private fun loadPlaylist(
        cookies: String,
        config: WebConfig,
        playlistId: String,
    ): List<YouTubeTrack> {
        val id = playlistId.removePrefix("VL")
        val browseId = "VL$id"
        val tracks = LinkedHashMap<String, YouTubeTrack>()
        val seenTokens = HashSet<String>()
        var page = browse(config, cookies, JSONObject().put("browseId", browseId))
        var pages = 0
        while (pages < MAX_PAGES && tracks.size < MAX_TRACKS) {
            val before = tracks.size
            // On the first page keep to the playlist shelf so that any
            // "related" rows elsewhere in the response are ignored.
            val scope = if (pages == 0) findPlaylistShelf(page) ?: page else page
            collectTrackCards(scope, tracks)
            if (tracks.size >= MAX_TRACKS || tracks.size == before) break
            val token = findContinuation(scope) ?: findContinuation(page) ?: break
            if (!seenTokens.add(token)) break
            page = browse(config, cookies, JSONObject().put("continuation", token))
            pages++
        }
        if (pages == 0 && tracks.isEmpty() && signedInFlag(page) == "0") {
            Diag.w(
                "YouTubeAccount",
                "playlist $id rejected: signed_in=0 cookies=${cookieNames(cookies)}",
            )
            throw YouTubeAuthException(
                "Google did not accept the saved session. " +
                    "Try again, or sign in again."
            )
        }
        Diag.i(
            "YouTubeAccount",
            "playlist $id tracks=${tracks.size} pages=${pages + 1}",
        )
        return tracks.values.toList()
    }

    private fun requireCookies(context: Context): String {
        val cookies = cookieHeader(context)
        if (!hasSession(cookies)) {
            throw YouTubeException("Sign in to YouTube Music first.")
        }
        return cookies
    }

    // ------------------------------------------------------------------ http

    private class WebConfig(val version: String, val visitorData: String)

    private fun loadWebConfig(cookies: String): WebConfig {
        val body = try {
            val connection = (URL("https://music.youtube.com/").openConnection() as HttpURLConnection)
                .apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    setRequestProperty("User-Agent", UA)
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                    if (cookies.isNotBlank()) {
                        setRequestProperty("Cookie", requestCookies(cookies))
                    }
                }
            try {
                if (connection.responseCode !in 200..299) ""
                else connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            ""
        }
        val version = Regex("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"")
            .find(body)
            ?.groupValues
            ?.getOrNull(1)
            ?.ifBlank { defaultVersion() }
            ?: defaultVersion()
        val visitor = Regex("\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"")
            .find(body)
            ?.groupValues
            ?.getOrNull(1)
            .orEmpty()
        return WebConfig(version, visitor)
    }

    private fun browse(config: WebConfig, cookies: String, request: JSONObject): JSONObject {
        val client = JSONObject().apply {
            put("clientName", "WEB_REMIX")
            put("clientVersion", config.version)
            put("hl", "en")
            put("gl", "US")
            put("visitorData", config.visitorData)
            put("userAgent", UA)
        }
        request.put("context", JSONObject().put("client", client))
        val payload = request.toString().toByteArray(Charsets.UTF_8)

        val connection = (URL(BROWSE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 25_000
            doOutput = true
            setFixedLengthStreamingMode(payload.size)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            setRequestProperty("X-YouTube-Client-Name", CLIENT_NAME)
            setRequestProperty("X-YouTube-Client-Version", config.version)
            setRequestProperty(
                "X-Goog-Visitor-Id",
                URLEncoder.encode(config.visitorData, "UTF-8"),
            )
            setRequestProperty("Origin", "https://music.youtube.com")
            setRequestProperty("X-Origin", "https://music.youtube.com")
            setRequestProperty("Referer", "https://music.youtube.com/")
            setRequestProperty("Cookie", requestCookies(cookies))
            setRequestProperty("X-Goog-AuthUser", "0")
            authHeader(cookies)?.let { setRequestProperty("Authorization", it) }
        }
        try {
            connection.outputStream.use { it.write(payload) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()
            when {
                code == 401 || code == 403 -> {
                    Diag.w(
                        "YouTubeAccount",
                        "browse HTTP $code cookies=${cookieNames(cookies)} " +
                            "body=" + text.replace('\n', ' ').take(200),
                    )
                    throw YouTubeAuthException(
                        "Your Google session expired. Sign in again."
                    )
                }

                code !in 200..299 ->
                    throw YouTubeException("YouTube Music request failed (HTTP $code).")
            }
            return try {
                JSONObject(text)
            } catch (_: Exception) {
                throw YouTubeException("Unexpected response from YouTube Music. Try again.")
            }
        } catch (e: SocketTimeoutException) {
            throw YouTubeException("YouTube Music took too long to respond. Check your connection.")
        } catch (e: IOException) {
            throw YouTubeException("Can't reach YouTube Music. Check your internet connection.")
        } finally {
            connection.disconnect()
        }
    }

    private fun authHeader(cookies: String): String? {
        // Current YouTube web requests authorize with SAPISIDHASH (SAPISID),
        // SAPISID1PHASH (__Secure-1PAPISID) and SAPISID3PHASH
        // (__Secure-3PAPISID) together. Sending all available hashes keeps
        // fresh sessions working across Google's rotating cookie variants.
        val timestamp = System.currentTimeMillis() / 1000
        val origin = "https://music.youtube.com"
        fun hash(value: String): String = MessageDigest.getInstance("SHA-1")
            .digest("$timestamp $value $origin".toByteArray())
            .joinToString("") { "%02x".format(it) }

        val parts = ArrayList<String>(3)
        val primary = cookieValue(cookies, "SAPISID")
            ?: cookieValue(cookies, "__Secure-3PAPISID")
        if (primary != null) {
            parts += "SAPISIDHASH ${timestamp}_${hash(primary)}"
        }
        cookieValue(cookies, "__Secure-1PAPISID")?.let { value ->
            parts += "SAPISID1PHASH ${timestamp}_${hash(value)}"
        }
        cookieValue(cookies, "__Secure-3PAPISID")?.let { value ->
            parts += "SAPISID3PHASH ${timestamp}_${hash(value)}"
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    private fun cookieValue(cookies: String, name: String): String? = cookies
        .split(';')
        .map { it.trim() }
        .firstOrNull { it.startsWith("$name=") }
        ?.substringAfter('=')
        ?.takeIf { it.isNotBlank() }

    /** Adds the consent cookie YouTube Music expects on its API calls. */
    private fun requestCookies(cookies: String): String =
        if (cookieValue(cookies, "SOCS") != null) cookies else "$cookies; SOCS=CAI"

    /** Cookie names only, for diagnostics; never log the session values. */
    private fun cookieNames(cookies: String): String = cookies
        .split(';')
        .map { it.trim().substringBefore('=') }
        .filter { it.isNotBlank() }
        .joinToString(",")

    // --------------------------------------------------------------- parsing

    private fun collectPlaylistCards(
        value: Any?,
        out: MutableMap<String, YouTubePlaylist>,
    ) {
        when (value) {
            is JSONObject -> {
                val card = value.optJSONObject("musicTwoRowItemRenderer")
                    ?: value.optJSONObject("musicResponsiveListItemRenderer")
                card?.let { parsePlaylistCard(it)?.let { playlist -> out[playlist.id] = playlist } }
                for (key in value.keys()) collectPlaylistCards(value.opt(key), out)
            }

            is JSONArray -> for (i in 0 until value.length()) {
                collectPlaylistCards(value.opt(i), out)
            }
        }
    }

    private fun parsePlaylistCard(item: JSONObject): YouTubePlaylist? {
        val browseId = findBrowseId(item) ?: return null
        val id = browseId.removePrefix("VL").takeIf { it.isNotBlank() } ?: return null
        val title = runsText(item.optJSONObject("title"))
            ?: flexText(item, 0).takeIf { it.isNotBlank() }
            ?: return null
        val subtitle = runsText(item.optJSONObject("subtitle")) ?: flexText(item, 1)
        return YouTubePlaylist(
            id = id,
            title = title,
            channelTitle = subtitle,
            thumbnailUrl = largestThumbnail(item),
            tracks = emptyList(),
        )
    }

    private fun collectTrackCards(
        value: Any?,
        out: MutableMap<String, YouTubeTrack>,
    ) {
        when (value) {
            is JSONObject -> {
                value.optJSONObject("musicResponsiveListItemRenderer")?.let { item ->
                    parseTrackCard(item, out.size)?.let { track -> out[track.videoId] = track }
                }
                for (key in value.keys()) collectTrackCards(value.opt(key), out)
            }

            is JSONArray -> for (i in 0 until value.length()) {
                collectTrackCards(value.opt(i), out)
            }
        }
    }

    private fun parseTrackCard(item: JSONObject, position: Int): YouTubeTrack? {
        val videoId = item.optJSONObject("playlistItemData")
            ?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: findVideoId(item)
            ?: return null
        val title = flexText(item, 0).ifBlank { "Untitled" }
        val artist = flexText(item, 1).ifBlank { "YouTube Music" }
        val durationText = fixedText(item).takeIf { it.contains(':') }
            ?: flexText(item, 2).takeIf { it.contains(':') }
            ?: flexText(item, 1).takeIf { it.contains(':') }
        return YouTubeTrack(
            videoId = videoId,
            title = title,
            artist = artist,
            position = position,
            durationMs = parseDurationMs(durationText.orEmpty()),
            thumbnailUrl = largestThumbnail(item),
        )
    }

    private fun findBrowseId(value: Any?): String? {
        when (value) {
            is JSONObject -> {
                val id = value.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    .orEmpty()
                if (id.startsWith("VL") && id.length > 2) return id
                for (key in value.keys()) findBrowseId(value.opt(key))?.let { return it }
            }

            is JSONArray -> for (i in 0 until value.length()) {
                findBrowseId(value.opt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findVideoId(value: Any?): String? {
        when (value) {
            is JSONObject -> {
                value.optJSONObject("watchEndpoint")
                    ?.optString("videoId")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
                for (key in value.keys()) findVideoId(value.opt(key))?.let { return it }
            }

            is JSONArray -> for (i in 0 until value.length()) {
                findVideoId(value.opt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findContinuation(value: Any?): String? {
        when (value) {
            is JSONObject -> {
                value.optJSONObject("continuationCommand")
                    ?.optString("token")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
                value.optJSONObject("nextContinuationData")
                    ?.optString("continuation")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
                for (key in value.keys()) findContinuation(value.opt(key))?.let { return it }
            }

            is JSONArray -> for (i in 0 until value.length()) {
                findContinuation(value.opt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findPlaylistShelf(value: Any?): JSONObject? {
        when (value) {
            is JSONObject -> {
                value.optJSONObject("musicPlaylistShelfRenderer")?.let { return it }
                for (key in value.keys()) {
                    findPlaylistShelf(value.opt(key))?.let { return it }
                }
            }

            is JSONArray -> for (i in 0 until value.length()) {
                findPlaylistShelf(value.opt(i))?.let { return it }
            }
        }
        return null
    }

    /**
     * True when Google treated the request as the signed-in account. Only used
     * to turn an empty library into a clear "sign in again" message.
     */
    private fun signedInFlag(page: JSONObject): String? {
        val text = page.toString()
        val ytLi = Regex("\"key\":\"yt_li\",\"value\":\"(\\d)\"")
            .find(text)?.groupValues?.getOrNull(1)
        val loggedIn = Regex("\"key\":\"logged_in\",\"value\":\"(\\d)\"")
            .find(text)?.groupValues?.getOrNull(1)
        return when {
            ytLi == "1" || loggedIn == "1" -> "1"
            ytLi == "0" || loggedIn == "0" -> "0"
            else -> null
        }
    }

    private fun runsText(root: JSONObject?): String? {
        if (root == null) return null
        root.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = root.optJSONArray("runs") ?: return null
        val text = buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }
        return text.takeIf { it.isNotBlank() }
    }

    private fun flexText(item: JSONObject, index: Int): String {
        val column = item.optJSONArray("flexColumns")?.optJSONObject(index) ?: return ""
        val renderer = column.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?: return ""
        return runsText(renderer.optJSONObject("text")).orEmpty()
    }

    private fun fixedText(item: JSONObject): String {
        val columns = item.optJSONArray("fixedColumns") ?: return ""
        for (i in 0 until columns.length()) {
            val renderer = columns.optJSONObject(i)
                ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                ?: continue
            runsText(renderer.optJSONObject("text"))?.let { return it }
        }
        return ""
    }

    private fun largestThumbnail(value: Any?): String? {
        var best: String? = null
        var bestWidth = -1
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val width = node.optInt("width", 0)
                    val url = node.optString("url").orEmpty()
                    if (url.isNotBlank() && width >= bestWidth) {
                        best = url
                        bestWidth = width
                    }
                    for (key in node.keys()) walk(node.opt(key))
                }

                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(value)
        return best
    }

    private fun parseDurationMs(text: String): Long {
        val parts = text.trim().split(':')
        if (parts.size < 2) return 0L
        var seconds = 0L
        for (part in parts) {
            val value = part.filter { it.isDigit() }.toLongOrNull() ?: return 0L
            seconds = seconds * 60 + value
        }
        return seconds * 1000
    }
}
