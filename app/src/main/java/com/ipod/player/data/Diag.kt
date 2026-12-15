package com.ipod.player.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.ipod.player.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last few hundred playback and streaming messages in memory so the
 * iPod can show them on screen and share them without a computer. Every line
 * still goes to logcat too, so `adb logcat` stays the authoritative source.
 */
object Diag {

    private const val LIMIT = 400

    private val lines = ArrayDeque<String>()
    private val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun i(tag: String, message: String) = add(tag, message, Log.INFO)

    fun w(tag: String, message: String) = add(tag, message, Log.WARN)

    fun w(tag: String, message: String, error: Throwable) =
        add(tag, "$message: ${error.javaClass.simpleName}: ${error.message}", Log.WARN)

    fun e(tag: String, message: String) = add(tag, message, Log.ERROR)

    private fun add(tag: String, message: String, priority: Int) {
        when (priority) {
            Log.WARN -> Log.w(tag, message)
            Log.ERROR -> Log.e(tag, message)
            else -> Log.i(tag, message)
        }
        val time = synchronized(stamp) { stamp.format(Date()) }
        synchronized(lines) {
            lines.addLast("$time $tag: $message")
            while (lines.size > LIMIT) lines.removeFirst()
        }
    }

    /** The installed System WebView, read without initialising Chromium. */
    fun webViewVersion(): String = runCatching {
        android.webkit.WebView.getCurrentWebViewPackage()?.versionName
    }.getOrNull().orEmpty().ifBlank { "unknown" }

    fun recent(): List<String> = synchronized(lines) { lines.toList() }

    /** A shareable snapshot: app, device and WebView details plus the log. */
    fun report(context: Context): String = buildString {
        appendLine("iPod ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine(
            "${Build.MANUFACTURER} ${Build.MODEL} · " +
                "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
        )
        appendLine("System WebView ${webViewVersion()}")
        readCrash(context)?.let { crash ->
            appendLine()
            appendLine("--- last crash ---")
            appendLine(crash)
        }
        appendLine()
        appendLine("--- playback log ---")
        val captured = recent()
        if (captured.isEmpty()) {
            appendLine("(nothing logged yet)")
        } else {
            captured.forEach { appendLine(it) }
        }
    }

    fun share(context: Context) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "iPod playback log")
            putExtra(Intent.EXTRA_TEXT, report(context))
        }
        context.startActivity(
            Intent.createChooser(intent, "Share playback log")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // Crash capture -----------------------------------------------------------

    private const val CRASH_MAX_AGE_MS = 72L * 60 * 60 * 1000

    // Scoping the file to the version means a crash from an older install is
    // never reported as "last launch" after an update.
    private fun crashFile(context: Context) =
        File(context.filesDir, "last-crash-${BuildConfig.VERSION_CODE}.txt")

    private fun crashIsRecent(context: Context): Boolean {
        val current = crashFile(context)
        context.filesDir.listFiles { file ->
            file.name.startsWith("last-crash") && file.name != current.name
        }?.forEach { runCatching { it.delete() } }
        if (!current.exists()) return false
        val recent = System.currentTimeMillis() - current.lastModified() < CRASH_MAX_AGE_MS
        if (!recent) runCatching { current.delete() }
        return recent
    }

    fun hasCrash(context: Context): Boolean = crashIsRecent(context)

    fun clearCrash(context: Context) {
        runCatching { crashFile(context).delete() }
    }

    private fun readCrash(context: Context): String? = runCatching {
        crashFile(context)
            .takeIf { crashIsRecent(context) }
            ?.readText()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /**
     * Saves any uncaught crash so the next launch can show exactly what went
     * wrong, instead of the app just closing with no explanation.
     */
    fun installCrashHandler(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                crashFile(app).writeText(
                    "iPod ${BuildConfig.VERSION_NAME} on ${Build.MANUFACTURER} " +
                        "${Build.MODEL}, Android ${Build.VERSION.RELEASE} " +
                        "(SDK ${Build.VERSION.SDK_INT})\n\n" +
                        Log.getStackTraceString(error)
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
