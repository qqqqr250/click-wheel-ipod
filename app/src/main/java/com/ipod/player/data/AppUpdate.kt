package com.ipod.player.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.ipod.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class UpdateRelease(
    val version: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val notes: String,
    val pageUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: UpdateRelease) : UpdateState
    data class Downloading(val release: UpdateRelease, val percent: Int) : UpdateState
    data class Ready(val release: UpdateRelease, val file: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

class UpdateException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Finds new releases on GitHub, downloads the signed APK and hands it to
 * Android's package installer. Installing an update over the existing app with
 * the same signing key is an in-place update: settings, playlists, the Google
 * session and the WebView cookie store all stay on the device.
 */
object AppUpdate {

    private const val UA = "iPod-Android/${BuildConfig.VERSION_NAME}"
    private const val GITHUB_DOWNLOAD_PREFIX =
        "https://github.com/qqqqr250/click-wheel-ipod/releases/download/"
    private const val RELEASES_PAGE =
        "https://github.com/qqqqr250/click-wheel-ipod/releases"
    private const val MAX_APK_BYTES = 120L * 1024 * 1024

    private fun apiUrl(): String = BuildConfig.UPDATE_API_URL.ifBlank {
        "https://api.github.com/repos/qqqqr250/click-wheel-ipod/releases/latest"
    }

    suspend fun check(): UpdateState = withContext(Dispatchers.IO) {
        try {
            checkBlocking()
        } catch (e: UpdateException) {
            throw e
        } catch (e: Exception) {
            throw UpdateException(
                "Couldn't reach GitHub. Check your internet connection.",
                e,
            )
        }
    }

    private fun checkBlocking(): UpdateState {
        val connection = (URL(apiUrl()).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", UA)
        }
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw UpdateException(
                    if (code == 403 || code == 429) {
                        "GitHub is busy right now. Try again in a little while."
                    } else {
                        "Couldn't check for updates (HTTP $code)."
                    }
                )
            }
            val body = connection.inputStream.use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            val json = JSONObject(body)
            val tag = if (json.isNull("tag_name")) "" else json.optString("tag_name")
            val version = tag.trim().removePrefix("v").removePrefix("V")
            if (version.isEmpty()) {
                throw UpdateException("GitHub returned a release without a version.")
            }
            if (!isNewerVersion(version, BuildConfig.VERSION_NAME)) {
                return UpdateState.UpToDate
            }
            val assets = json.optJSONArray("assets") ?: JSONArray()
            var preferred: JSONObject? = null
            var fallback: JSONObject? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                if (name == "ipod-$version.apk") {
                    preferred = asset
                    break
                }
                if (fallback == null) fallback = asset
            }
            val chosen = preferred ?: fallback
                ?: throw UpdateException("The $version release has no APK attached.")
            val downloadUrl = chosen.optString("browser_download_url")
            if (!isAllowedDownloadUrl(downloadUrl)) {
                throw UpdateException("The update link from GitHub is not trusted.")
            }
            val pageUrl = if (json.isNull("html_url")) "" else json.optString("html_url")
            return UpdateState.Available(
                UpdateRelease(
                    version = version,
                    assetName = chosen.optString("name"),
                    downloadUrl = downloadUrl,
                    sizeBytes = chosen.optLong("size"),
                    notes = if (json.isNull("body")) "" else json.optString("body").trim(),
                    pageUrl = pageUrl.takeIf { it.startsWith("https://github.com/") }
                        ?: RELEASES_PAGE,
                )
            )
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Debug builds may point the checker at a local test server; release builds
     * only ever download from this project's GitHub release assets.
     */
    private fun isAllowedDownloadUrl(url: String): Boolean {
        if (url.startsWith(GITHUB_DOWNLOAD_PREFIX)) return true
        return BuildConfig.DEBUG &&
            (url.startsWith("https://") || url.startsWith("http://"))
    }

    fun isNewerVersion(remote: String, current: String): Boolean {
        val r = versionParts(remote)
        val c = versionParts(current)
        val size = maxOf(r.size, c.size)
        for (i in 0 until size) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun versionParts(version: String): List<Int> {
        val core = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (core.isEmpty()) return listOf(0)
        return core.split('.').map { it.toIntOrNull() ?: 0 }
    }

    suspend fun download(
        context: Context,
        release: UpdateRelease,
        onProgress: suspend (Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.applicationContext.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { file ->
            if (file.name != release.assetName) runCatching { file.delete() }
        }
        val target = File(dir, release.assetName)
        val part = File(dir, release.assetName + ".part")
        runCatching { part.delete() }
        val connection = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw UpdateException("Couldn't download the update (HTTP $code).")
            }
            val total = connection.contentLengthLong
            if (total > MAX_APK_BYTES) {
                throw UpdateException("The update file is larger than expected.")
            }
            var downloaded = 0L
            var lastPercent = -1
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) {
                            throw UpdateException("The update file is larger than expected.")
                        }
                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
            if (total > 0 && part.length() != total) {
                throw UpdateException("The update download was incomplete. Try again.")
            }
            if (release.sizeBytes > 0 && part.length() != release.sizeBytes) {
                throw UpdateException("The update download was incomplete. Try again.")
            }
            verifyApk(context, part)
            runCatching { target.delete() }
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            onProgress(100)
            target
        } catch (e: UpdateException) {
            runCatching { part.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { part.delete() }
            throw UpdateException(
                "Couldn't download the update. Check your internet connection.",
                e,
            )
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Refuses anything that is not this app, not newer than the installed
     * build, or not signed by the same key. Matching the signing key is what
     * lets Android update in place instead of demanding an uninstall.
     */
    @Suppress("DEPRECATION")
    private fun verifyApk(context: Context, file: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw UpdateException("The downloaded file is not a valid app.")
        if (archive.packageName != context.packageName) {
            throw UpdateException("The update is for a different app.")
        }
        val installed = pm.getPackageInfo(context.packageName, flags)
        val installedCode = if (Build.VERSION.SDK_INT >= 28) {
            installed.longVersionCode
        } else {
            installed.versionCode.toLong()
        }
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) {
            archive.longVersionCode
        } else {
            archive.versionCode.toLong()
        }
        if (archiveCode <= installedCode) {
            throw UpdateException("The downloaded app is not newer than this version.")
        }
        val installedDigests = signerDigests(installed)
        val archiveDigests = signerDigests(archive)
        if (installedDigests.isEmpty() || !installedDigests.any { it in archiveDigests }) {
            throw UpdateException(
                "The update is not signed by the same key as this app. " +
                    "Install the official release from GitHub."
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): List<String> {
        val certs = if (Build.VERSION.SDK_INT >= 28) {
            val signing = info.signingInfo ?: return emptyList()
            if (signing.hasMultipleSigners()) {
                signing.apkContentsSigners
            } else {
                signing.signingCertificateHistory
            }
        } else {
            info.signatures
        } ?: return emptyList()
        return certs.map { cert ->
            MessageDigest.getInstance("SHA-256")
                .digest(cert.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }
    }

    fun clearDownloads(context: Context) {
        runCatching {
            File(context.applicationContext.cacheDir, "updates")
                .listFiles()
                ?.forEach { it.delete() }
        }
    }

    fun canInstall(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun installerIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.updates",
            file,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("apk", uri)
        }
    }
}
