package com.ipod.player.data

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import com.ipod.player.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs the two pieces of JavaScript that YouTube's web player needs but that
 * cannot reasonably be reimplemented in Kotlin:
 *
 *  - BotGuard, which mints the proof-of-origin token bound to a video id.
 *  - YouTube's `n` signature transform, which unlocks the SABR URL.
 *
 * Both run in a blank page on the youtube.com origin. Nothing is rendered and
 * no audio is fetched here.
 *
 * The page lives on its own looper thread. Constructing a WebView and starting
 * its renderer can take seconds, and doing that on the UI thread would freeze
 * the click wheel and can trip Android's input-dispatch timeout. The thread is
 * process-wide and is reused for every track.
 */
object YouTubeWeb {

    private const val TAG = "YouTubeWeb"
    private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
    private const val GOOG_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
    private const val BOTGUARD_CREATE = "https://www.youtube.com/api/jnn/v1/Create"
    private const val BOTGUARD_GENERATE = "https://www.youtube.com/api/jnn/v1/GenerateIT"
    private const val FALLBACK_PAGE =
        "<!doctype html><html><head><meta charset=\"utf-8\"></head><body></body></html>"

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/154.0.0.0 Safari/537.36"

    // BotGuard expects a desktop-shaped environment.
    private const val DESKTOP_SCRIPT =
        "(function(){try{Object.defineProperty(navigator,'platform',{get:function(){return 'Win32';}});}catch(e){}" +
            "try{Object.defineProperty(navigator,'webdriver',{get:function(){return false;}});}catch(e){}" +
            "window.chrome=window.chrome||{runtime:{}};})();"

    private val pending = ConcurrentHashMap<String, CompletableDeferred<Any?>>()
    private val mintMutex = Mutex()
    private val playerMutex = Mutex()
    private val attachMutex = Mutex()

    @Volatile private var appContext: Context? = null
    @Volatile private var webThread: HandlerThread? = null
    @Volatile private var webHandler: Handler? = null

    @Volatile private var webView: WebView? = null
    @Volatile private var pageReady = CompletableDeferred<Unit>()
    @Volatile private var helperInstalled = false
    @Volatile private var assetScript: String? = null

    @Volatile private var sabrSupported = true
    @Volatile private var debugForceSabr = false
    @Volatile private var minterInstalled = false
    @Volatile private var minterUntilMs = 0L
    @Volatile private var nsigLoaded = false
    @Volatile private var signatureTimestamp = 0

    /** Remembers the application context and starts the page thread. */
    fun register(activity: Activity) {
        if (appContext != null) return
        val context = activity.applicationContext ?: activity
        appContext = context
        val thread = HandlerThread("youtube-web").apply { start() }
        webThread = thread
        webHandler = Handler(thread.looper)
        sabrSupported = detectSabrSupport(context)
        assetScript = runCatching {
            context.assets.open("youtube_web.js")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        }.getOrNull()
    }

    /** True when the hidden page can be created. */
    fun isAttached(): Boolean = appContext != null

    /**
     * True when the system WebView is new enough for YouTube to trust the
     * BotGuard tokens it mints. WebViews before Chrome 100 (Android 11-era
     * system images, for example) produce tokens that SABR rejects, so those
     * devices use the direct-URL client instead.
     */
    fun supportsSabr(): Boolean = sabrSupported || (BuildConfig.DEBUG && debugForceSabr)

    /** Debug builds only: exercise SABR even on WebViews that mint bad tokens. */
    fun forceSabrForDebug() {
        if (BuildConfig.DEBUG) debugForceSabr = true
    }

    private fun detectSabrSupport(context: Context): Boolean {
        // Reading the installed provider's version is cheap; asking for the
        // default user agent would initialise Chromium on the calling thread.
        val version = runCatching {
            android.webkit.WebView.getCurrentWebViewPackage()?.versionName
        }.getOrNull().orEmpty()
        val major = version.substringBefore('.').toIntOrNull() ?: 0
        Log.i(TAG, "system WebView $version")
        return major >= 100
    }

    private suspend fun ensureReady() {
        if (webView == null) {
            val handler = webHandler
                ?: throw YouTubeException("YouTube helper is not ready.")
            attachMutex.withLock {
                if (webView == null) handler.post { attachNow() }
            }
        }
        if (!pageReady.isCompleted) {
            try {
                withTimeout(90_000) { pageReady.await() }
            } catch (timeout: TimeoutCancellationException) {
                // The renderer never came up. Throw the page away so the next
                // attempt starts a fresh one instead of waiting forever.
                destroyInternal()
                throw YouTubeException("YouTube helper did not start.")
            }
        }
    }

    private fun attachNow() {
        val context = appContext ?: return
        if (webView != null) return
        Log.i(TAG, "creating hidden page")
        val view = HiddenWebView(context)
        view.setBackgroundColor(0)
        view.isFocusable = false
        view.isFocusableInTouchMode = false
        view.visibility = View.VISIBLE
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            userAgentString = BROWSER_UA
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            loadWithOverviewMode = false
            useWideViewPort = false
        }
        view.addJavascriptInterface(
            object {
                @JavascriptInterface
                fun post(message: String) = onBridgeMessage(message)
            },
            "IpodBridge",
        )
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                Log.i(TAG, "hidden page loading")
            }

            override fun onPageFinished(view: WebView, url: String) {
                Log.i(TAG, "hidden page finished")
                installHelper(view)
            }

            override fun onReceivedError(
                view: WebView,
                request: android.webkit.WebResourceRequest,
                error: android.webkit.WebResourceError,
            ) {
                if (request.isForMainFrame) loadFallbackPage(view)
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: android.webkit.RenderProcessGoneDetail,
            ): Boolean {
                Log.w(TAG, "hidden page renderer stopped")
                if (view === webView) destroyInternal()
                return true
            }
        }
        webView = view
        try {
            view.evaluateJavascript(DESKTOP_SCRIPT, null)
        } catch (e: Exception) {
            Log.w(TAG, "desktop environment script failed", e)
        }
        // The page is never shown, but resumeTimers keeps JavaScript timers at
        // full rate instead of background-throttled.
        try {
            view.onResume()
            view.resumeTimers()
        } catch (_: Exception) {
        }
        // A real youtube.com document gives the page the right origin for the
        // player script and BotGuard. robots.txt is tiny and has no scripts of
        // its own, so the page stays completely blank.
        view.loadUrl("https://www.youtube.com/robots.txt")
    }

    private fun loadFallbackPage(view: WebView) {
        if (view !== webView) return
        helperInstalled = false
        view.loadDataWithBaseURL(
            "https://www.youtube.com/",
            FALLBACK_PAGE,
            "text/html",
            "utf-8",
            null,
        )
    }

    private fun installHelper(view: WebView) {
        if (helperInstalled || view !== webView) return
        val script = assetScript ?: return
        helperInstalled = true
        view.evaluateJavascript(script, null)
        view.evaluateJavascript("typeof window.__ipodRun") { result ->
            if (view !== webView) return@evaluateJavascript
            if (result?.contains("function") == true) {
                if (!pageReady.isCompleted) {
                    pageReady.complete(Unit)
                    Log.i(TAG, "hidden page ready")
                }
            } else {
                helperInstalled = false
                loadFallbackPage(view)
            }
        }
    }

    private fun onBridgeMessage(message: String) {
        val root = runCatching { JSONObject(message) }.getOrNull() ?: return
        val id = root.optString("id")
        val waiter = pending.remove(id) ?: return
        if (root.optBoolean("ok")) {
            waiter.complete(root.opt("value"))
        } else {
            waiter.completeExceptionally(
                YouTubeException(root.optString("error").ifBlank { "YouTube script failed." })
            )
        }
    }

    private suspend fun eval(code: String, timeoutMs: Long = 30_000): Any? {
        ensureReady()
        val handler = webHandler
            ?: throw YouTubeException("YouTube helper is not ready.")
        val id = UUID.randomUUID().toString()
        val waiter = CompletableDeferred<Any?>()
        pending[id] = waiter
        val script = "window.__ipodRun(${JSONObject.quote(id)}, async () => { $code });"
        handler.post {
            val view = webView
            if (view == null) {
                pending.remove(id)?.completeExceptionally(
                    YouTubeException("YouTube helper is not ready.")
                )
            } else {
                view.evaluateJavascript(script, null)
            }
        }
        return try {
            withTimeout(timeoutMs) { waiter.await() }
        } finally {
            pending.remove(id)
        }
    }

    /**
     * Mints a proof-of-origin token bound to [videoId]. The BotGuard setup is
     * shared by all tracks and refreshed at half of the token lifetime.
     */
    suspend fun mintPoToken(videoId: String): String = mintMutex.withLock {
        ensureReady()
        if (minterInstalled && System.currentTimeMillis() < minterUntilMs) {
            val cached = runCatching { mint(videoId) }.getOrNull()
            if (!cached.isNullOrBlank()) return@withLock cached
            minterInstalled = false
        }

        val challenge = fetchChallenge()
        val answer = eval(
            "return await window.__ipodMintSetup(" +
                "${JSONObject.quote(challenge.globalName)}, " +
                "${JSONObject.quote(challenge.program)}, " +
                "${JSONObject.quote(challenge.interpreter)});",
            60_000,
        ) as? String ?: throw YouTubeException("BotGuard returned no answer.")

        val integrity = generateIntegrityToken(answer)
        eval("return await window.__ipodInstallMinter(${JSONObject.quote(integrity.token)});")
        minterInstalled = true
        minterUntilMs = System.currentTimeMillis() + integrity.lifetimeMs / 2
        Log.i(TAG, "BotGuard minter ready (token ${integrity.token.length} chars)")

        mint(videoId)
    }

    private suspend fun mint(videoId: String): String {
        val token = eval("return await window.__ipodMint(${JSONObject.quote(videoId)});") as? String
        if (token.isNullOrBlank()) throw YouTubeException("BotGuard minted no token.")
        Log.i(TAG, "poToken minted (${token.length} chars)")
        return token
    }

    /**
     * Loads YouTube's player script once and extracts its signature timestamp
     * and `n` transform. The script itself never enters this process.
     */
    suspend fun ensurePlayerScript(): Int = playerMutex.withLock {
        ensureReady()
        if (nsigLoaded && signatureTimestamp > 0) return@withLock signatureTimestamp
        val result = eval("return await window.__ipodLoadPlayer();", 90_000) as? JSONObject
            ?: throw YouTubeException("YouTube player script did not load.")
        val sts = result.optInt("sts")
        if (sts <= 0) throw YouTubeException("YouTube returned no signature timestamp.")
        signatureTimestamp = sts
        nsigLoaded = true
        Log.i(TAG, "player script ready (sts $sts)")
        sts
    }

    /** Returns [url] with the `n` parameter transformed by YouTube's player. */
    suspend fun decipher(url: String): String {
        ensurePlayerScript()
        val before = url.substringAfter("n=", "").substringBefore('&')
        val result = eval("return await window.__ipodDecipher(${JSONObject.quote(url)});") as? String
            ?: throw YouTubeException("YouTube did not transform the stream URL.")
        val after = result.substringAfter("n=", "").substringBefore('&')
        Log.i(TAG, "n transform ${before.length} -> ${after.length} chars")
        return result
    }

    // --------------------------------------------------------------- botguard

    private data class Challenge(
        val globalName: String,
        val program: String,
        val interpreter: String,
    )

    private data class IntegrityToken(val token: String, val lifetimeMs: Long)

    private fun fetchChallenge(): Challenge {
        val body = JSONArray().put(REQUEST_KEY).toString()
        val text = postBotGuard(BOTGUARD_CREATE, body)
        val root = JSONArray(text)
        val data: JSONArray = if (root.length() > 1 && root.opt(1) is String) {
            val decoded = Base64.getDecoder().decode(normalizeBase64(root.getString(1)))
            val shifted = ByteArray(decoded.size) { i -> ((decoded[i].toInt() + 97) and 0xff).toByte() }
            JSONArray(String(shifted, Charsets.UTF_8))
        } else {
            root.optJSONArray(0) ?: root
        }

        val wrappedScript = data.optJSONArray(1)
        var interpreter = ""
        if (wrappedScript != null) {
            for (i in 0 until wrappedScript.length()) {
                if (wrappedScript.isNull(i)) continue
                val value = wrappedScript.opt(i) as? String ?: continue
                if (value.isNotBlank()) {
                    interpreter = value
                    break
                }
            }
        }
        val program = (data.opt(4) as? String).orEmpty()
        val globalName = (data.opt(5) as? String).orEmpty()
        if (interpreter.isBlank() || program.isBlank() || globalName.isBlank()) {
            throw YouTubeException("BotGuard challenge was incomplete.")
        }
        Log.i(
            TAG,
            "challenge $globalName program=${program.length} interpreter=${interpreter.length}",
        )
        return Challenge(globalName, program, interpreter)
    }

    private fun generateIntegrityToken(answer: String): IntegrityToken {
        val body = JSONArray().put(REQUEST_KEY).put(answer).toString()
        val text = postBotGuard(BOTGUARD_GENERATE, body)
        val root = JSONArray(text)
        val token = root.optString(0)
        if (token.isBlank()) {
            throw YouTubeException("BotGuard returned no integrity token.")
        }
        val lifetimeSeconds = root.optLong(1, 43_200L).coerceAtLeast(600L)
        return IntegrityToken(token, lifetimeSeconds * 1000L)
    }

    private fun postBotGuard(url: String, body: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json+protobuf")
            setRequestProperty("x-goog-api-key", GOOG_API_KEY)
            setRequestProperty("x-user-agent", "grpc-web-javascript/0.1")
            setRequestProperty("User-Agent", BROWSER_UA)
            setRequestProperty("Accept", "*/*")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw YouTubeException("BotGuard request failed (HTTP $code).")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeBase64(value: String): String {
        val normalized = value
            .replace('-', '+')
            .replace('_', '/')
            .replace('.', '=')
        val padding = (4 - normalized.length % 4) % 4
        return normalized + "=".repeat(padding)
    }

    private fun destroyInternal() {
        val view = webView
        webView = null
        helperInstalled = false
        pageReady = CompletableDeferred()
        minterInstalled = false
        minterUntilMs = 0L
        nsigLoaded = false
        signatureTimestamp = 0
        pending.values.forEach { it.cancel() }
        pending.clear()
        if (view != null) {
            val cleanup = Runnable {
                try {
                    view.destroy()
                } catch (_: Exception) {
                }
            }
            val handler = webHandler
            if (handler == null || Looper.myLooper() === handler.looper) {
                cleanup.run()
            } else {
                handler.post(cleanup)
            }
        }
    }

    /** A WebView that never draws or consumes touches. */
    private class HiddenWebView(context: Context) : WebView(context) {
        override fun onCheckIsTextEditor(): Boolean = false
    }
}
