package com.ipod.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.ipod.player.data.Diag
import com.ipod.player.data.YouTubeAccount

/**
 * A visible sign-in page for the user's own Google account.
 *
 * Search and streaming never need this. It exists only so the app can show the
 * playlists that already live in the user's YouTube Music library. The session
 * cookies Google sets here are handed back to [YouTubeAccount], which keeps
 * them in this app's private storage and only sends them to music.youtube.com.
 *
 * The page uses a desktop Chrome user agent because Google refuses its sign-in
 * flow to a browser it recognises as an embedded WebView.
 */
@Suppress("DEPRECATION")
class YouTubeSignInActivity : Activity() {

    companion object {
        const val EXTRA_COOKIES = "cookies"

        private const val START_URL =
            "https://accounts.google.com/ServiceLogin?service=youtube" +
                "&continue=https%3A%2F%2Fmusic.youtube.com%2F"

        /**
         * Google rejects embedded browsers that advertise themselves as desktop
         * Chrome while the WebView still sends Android client hints. Presenting
         * the same reduced mobile Chrome user agent the Play Store build sends
         * keeps the UA and the client hints consistent.
         */
        private fun chromeUserAgent(context: Context): String {
            val fallback = "158.0.0.0"
            val default = runCatching {
                android.webkit.WebSettings.getDefaultUserAgent(context)
            }.getOrDefault("")
            val version = Regex("Chrome/([\\d.]+)")
                .find(default)
                ?.groupValues
                ?.getOrNull(1)
                ?.ifBlank { fallback }
                ?: fallback
            return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/$version Mobile Safari/537.36"
        }

        fun intent(context: Context): Intent =
            Intent(context, YouTubeSignInActivity::class.java)
    }

    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION")
                view.setPadding(
                    0,
                    insets.systemWindowInsetTop,
                    0,
                    insets.systemWindowInsetBottom,
                )
                insets
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(8), dp(8))
        }
        val title = TextView(this).apply {
            text = "Sign in to YouTube Music"
            setTextColor(Color.WHITE)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            )
        }
        val cancel = Button(this).apply {
            text = "Cancel"
            setTextColor(Color.parseColor("#8E8E93"))
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { finishCancelled() }
        }
        val done = Button(this).apply {
            text = "Done"
            setTextColor(Color.parseColor("#4FB3FF"))
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { attemptFinish() }
        }
        header.addView(title)
        header.addView(cancel)
        header.addView(done)

        web = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        root.addView(header)
        root.addView(
            web,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )
        setContentView(root)

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = chromeUserAgent(this@YouTubeSignInActivity)
            loadsImagesAutomatically = true
            setSupportMultipleWindows(false)
            @Suppress("DEPRECATION")
            saveFormData = false
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val scheme = request.url.scheme.orEmpty()
                // Keep the whole sign-in flow in this page; ignore app links.
                return scheme != "http" && scheme != "https"
            }

            override fun onPageFinished(view: WebView, url: String) {
                val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
                Diag.i("SignIn", "finished on $host")
                // Google sets SAPISID on the YouTube domain only after a
                // successful login, whatever language the page title is in.
                if (host.endsWith("youtube.com") &&
                    YouTubeAccount.hasSession(YouTubeAccount.harvestCookies())
                ) {
                    attemptFinish(auto = true)
                    return
                }
                // The Music home page also means success; a consent prompt has
                // a different title and stays open.
                val title = view.title.orEmpty()
                if (host == "music.youtube.com" &&
                    title.contains("YouTube Music", ignoreCase = true)
                ) {
                    attemptFinish(auto = true)
                }
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: android.webkit.WebResourceError,
            ) {
                if (request.isForMainFrame) {
                    Diag.w("SignIn", "page error ${error.errorCode}")
                }
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: android.webkit.RenderProcessGoneDetail,
            ): Boolean {
                Diag.w("SignIn", "renderer stopped")
                finishCancelled()
                return true
            }
        }
        Diag.i("SignIn", "opening sign-in page")
        web.loadUrl(START_URL)
    }

    /**
     * Called when the page thinks it is done. Cookies are the source of truth:
     * Google sets SAPISID on the YouTube domain only after a successful login.
     */
    private fun attemptFinish(auto: Boolean = false) {
        if (isFinishing) return
        val cookies = YouTubeAccount.harvestCookies()
        if (!YouTubeAccount.hasSession(cookies)) {
            if (!auto) {
                android.widget.Toast.makeText(
                    this,
                    "Finish signing in to Google, then tap Done.",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
            return
        }
        CookieManager.getInstance().flush()
        Diag.i("SignIn", "session captured (${cookies.length} chars)")
        setResult(RESULT_OK, Intent().putExtra(EXTRA_COOKIES, cookies))
        finish()
    }

    private fun finishCancelled() {
        if (!isFinishing) {
            setResult(RESULT_CANCELED)
            finish()
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (web.canGoBack()) {
            web.goBack()
        } else {
            finishCancelled()
        }
    }

    override fun onDestroy() {
        runCatching {
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}
