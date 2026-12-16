package com.ipod.player.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ipod.player.BuildConfig
import com.ipod.player.YouTubeSignInActivity
import com.ipod.player.data.Album
import com.ipod.player.data.AppUpdate
import com.ipod.player.data.Diag
import com.ipod.player.data.MusicLibrary
import com.ipod.player.data.Song
import com.ipod.player.data.UpdateRelease
import com.ipod.player.data.UpdateState
import com.ipod.player.data.YouTubeAccount
import com.ipod.player.data.YouTubeAuthException
import com.ipod.player.data.YouTubeException
import com.ipod.player.data.YouTubeMusicApi
import com.ipod.player.data.YouTubePlaylist
import com.ipod.player.data.YouTubeStore
import com.ipod.player.data.YouTubeStreamClient
import com.ipod.player.data.YouTubeTrack
import com.ipod.player.player.Player
import com.ipod.player.player.RepeatMode
import com.ipod.player.player.SleepTimerOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min

private const val VISIBLE_ROWS = 6

@Composable
fun IpodApp(autoplayVideoId: String? = null) {
    val context = LocalContext.current

    val appearance = remember { AppearanceStore(context) }
    var deviceColor by remember { mutableStateOf(appearance.deviceColor) }
    var screenTheme by remember { mutableStateOf(appearance.screenTheme) }
    var clickSounds by remember { mutableStateOf(appearance.clickSounds) }
    var shuffleEnabled by remember { mutableStateOf(appearance.shuffle) }
    var repeatMode by remember { mutableStateOf(appearance.repeatMode) }
    var hapticsEnabled by remember { mutableStateOf(appearance.haptics) }
    var wheelSize by remember { mutableStateOf(appearance.wheelSize) }
    var wheelSensitivity by remember { mutableStateOf(appearance.wheelSensitivity) }
    var screenSize by remember { mutableStateOf(appearance.screenSize) }
    var splitScreen by remember { mutableStateOf(appearance.splitScreen) }
    var coverFlowStyle by remember { mutableStateOf(appearance.coverFlowStyle) }
    var immersive by remember { mutableStateOf(appearance.immersive) }
    var fullScreen by remember { mutableStateOf(appearance.fullScreen) }
    var showTutorial by remember { mutableStateOf(!appearance.tutorialSeen) }
    var showResetDialog by remember { mutableStateOf(false) }

    val view = LocalView.current
    val activity = context as? Activity
    SideEffect {
        IpodColors.apply(deviceColor, screenTheme)
        WheelSound.enabled = clickSounds
        WheelHaptics.enabled = hapticsEnabled
        Player.repeatMode = repeatMode
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (immersive) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    fun chooseDeviceColor(color: DeviceColor) {
        deviceColor = color
        appearance.deviceColor = color
    }

    fun toggleScreenTheme() {
        screenTheme = if (screenTheme == ScreenTheme.Light) {
            ScreenTheme.Dark
        } else {
            ScreenTheme.Light
        }
        appearance.screenTheme = screenTheme
    }

    fun toggleClickSounds() {
        clickSounds = !clickSounds
        appearance.clickSounds = clickSounds
    }

    fun toggleShuffle() {
        shuffleEnabled = !shuffleEnabled
        appearance.shuffle = shuffleEnabled
    }

    fun chooseRepeat(mode: RepeatMode) {
        repeatMode = mode
        appearance.repeatMode = mode
    }

    fun chooseSleepTimer(option: SleepTimerOption) {
        Player.setSleepTimerOption(option)
    }

    fun toggleHaptics() {
        hapticsEnabled = !hapticsEnabled
        appearance.haptics = hapticsEnabled
    }

    fun chooseWheelSize(size: WheelSize) {
        wheelSize = size
        appearance.wheelSize = size
    }

    fun chooseWheelSensitivity(sensitivity: WheelSensitivity) {
        wheelSensitivity = sensitivity
        appearance.wheelSensitivity = sensitivity
    }

    fun chooseScreenSize(size: ScreenSize) {
        screenSize = size
        appearance.screenSize = size
    }

    fun toggleSplitScreen() {
        splitScreen = !splitScreen
        appearance.splitScreen = splitScreen
    }

    fun chooseCoverFlowStyle(style: CoverFlowStyle) {
        coverFlowStyle = style
        appearance.coverFlowStyle = style
    }

    fun toggleImmersive() {
        immersive = !immersive
        appearance.immersive = immersive
    }

    fun toggleFullScreen() {
        fullScreen = !fullScreen
        appearance.fullScreen = fullScreen
    }

    fun finishTutorial() {
        showTutorial = false
        appearance.tutorialSeen = true
    }

    fun resetSettings() {
        appearance.reset()
        deviceColor = appearance.deviceColor
        screenTheme = appearance.screenTheme
        clickSounds = appearance.clickSounds
        shuffleEnabled = appearance.shuffle
        repeatMode = appearance.repeatMode
        hapticsEnabled = appearance.haptics
        wheelSize = appearance.wheelSize
        wheelSensitivity = appearance.wheelSensitivity
        screenSize = appearance.screenSize
        splitScreen = appearance.splitScreen
        coverFlowStyle = appearance.coverFlowStyle
        immersive = appearance.immersive
        fullScreen = appearance.fullScreen
        showResetDialog = false
        showTutorial = false
        Player.setSleepTimerOption(SleepTimerOption.Off)
        Toast.makeText(context, "Settings reset", Toast.LENGTH_SHORT).show()
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionAttempts by remember { mutableIntStateOf(0) }
    var songs by remember { mutableStateOf<List<Song>?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        granted = result[audioPermission] == true ||
            ContextCompat.checkSelfPermission(context, audioPermission) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun requestPermissions() {
        permissionAttempts++
        val permissions = mutableListOf(audioPermission)
        if (Build.VERSION.SDK_INT >= 33) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    LaunchedEffect(granted) {
        if (granted) {
            songs = withContext(Dispatchers.IO) {
                try {
                    MusicLibrary.querySongs(context)
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!granted) requestPermissions()
    }

    val nav = remember { mutableStateListOf(NavEntry(Screen.Home)) }
    val entry = nav.last()
    val screen = entry.screen

    val songList = songs.orEmpty()
    val albums = remember(songList) { MusicLibrary.albums(songList) }
    val artists = remember(songList) { MusicLibrary.artists(songList) }

    fun open(target: Screen) {
        nav.add(NavEntry(target))
    }

    fun goBack() {
        if (nav.size > 1) nav.removeAt(nav.lastIndex)
    }

    fun playQueue(list: List<Song>, index: Int, shuffle: Boolean = false) {
        if (list.isEmpty()) return
        Player.play(list, index, shuffle || shuffleEnabled)
        if (nav.last().screen !is Screen.NowPlaying) {
            nav.add(NavEntry(Screen.NowPlaying))
        }
    }

    // YouTube Music playlist import ------------------------------------------------

    val youtubeStore = remember { YouTubeStore(context) }
    val coroutineScope = rememberCoroutineScope()
    var youtubeApiKey by remember { mutableStateOf(youtubeStore.apiKey) }
    var youtubePlaylists by remember { mutableStateOf(youtubeStore.loadPlaylists()) }
    var searchQuery by remember { mutableStateOf("") }
    var importLink by remember { mutableStateOf("") }
    var apiKeyDraft by remember { mutableStateOf("") }
    var keyboardVisible by remember { mutableStateOf(true) }
    var keyboardShift by remember { mutableStateOf(false) }
    var keyboardSymbols by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    val lastLaunchCrashed = remember { Diag.hasCrash(context) }
    var youtubeBusy by remember { mutableStateOf<String?>(null) }
    var promptImportAfterKey by remember { mutableStateOf(false) }
    var youtubeSearchResults by remember { mutableStateOf<List<YouTubeTrack>>(emptyList()) }
    var accountSignedIn by remember { mutableStateOf(YouTubeAccount.isSignedIn(context)) }
    var accountExpired by remember { mutableStateOf(YouTubeAccount.isExpired(context)) }
    var accountPlaylists by remember { mutableStateOf<List<YouTubePlaylist>>(emptyList()) }
    var accountTracks by remember {
        mutableStateOf<Map<String, List<YouTubeTrack>>>(emptyMap())
    }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var updateDialog by remember { mutableStateOf<UpdateDialog?>(null) }
    var updateBusy by remember { mutableStateOf<String?>(null) }
    var updateBusyDetail by remember { mutableStateOf("From GitHub") }
    var waitingForInstallPermission by remember { mutableStateOf(false) }

    fun replaceCurrent(target: Screen) {
        if (nav.size > 1) {
            nav[nav.lastIndex] = NavEntry(target)
        } else {
            nav.add(NavEntry(target))
        }
    }

    fun beginInput(target: Screen) {
        keyboardVisible = true
        keyboardShift = false
        keyboardSymbols = false
        open(target)
    }

    /**
     * Shows a message inside the iPod display instead of a modal dialog.
     * Pressing MENU or choosing the action returns to the screen underneath.
     */
    fun showNotice(
        title: String,
        message: String,
        confirmLabel: String = "OK",
        action: YouTubeNoticeAction = YouTubeNoticeAction.None,
    ) {
        val notice = Screen.YouTubeNotice(title, message, confirmLabel, action)
        val top = nav.lastOrNull()?.screen
        if (top is Screen.YouTubeNotice) {
            nav[nav.lastIndex] = NavEntry(notice)
        } else {
            nav.add(NavEntry(notice))
        }
    }

    fun showYouTubeError(error: Exception) {
        showNotice(
            title = "YouTube Music",
            message = error.message?.takeIf { it.isNotBlank() }
                ?: "Something went wrong talking to YouTube. Try again.",
        )
    }

    fun showApiKeyNeeded() {
        showNotice(
            title = "API Key Needed",
            message = "Playlist import uses the official YouTube Data API. " +
                "Add a free API key first — it stays on this device.",
            confirmLabel = "Set API Key",
            action = YouTubeNoticeAction.SetApiKey,
        )
    }

    fun saveYouTubePlaylists(playlists: List<YouTubePlaylist>) {
        youtubePlaylists = playlists.sortedBy { it.title.lowercase() }
        youtubeStore.savePlaylists(youtubePlaylists)
    }

    fun importPlaylist(raw: String) {
        val playlistId = YouTubeMusicApi.parsePlaylistId(raw)
        if (playlistId == null) {
            showNotice(
                title = "Import Playlist",
                message = "That doesn't look like a playlist link. Copy the playlist " +
                    "link from YouTube Music and try again.",
            )
            return
        }
        if (youtubeApiKey.isBlank()) {
            showApiKeyNeeded()
            return
        }

        youtubeBusy = "Importing playlist…"
        coroutineScope.launch {
            try {
                val playlist = YouTubeMusicApi.fetchPlaylist(context, playlistId, youtubeApiKey)
                saveYouTubePlaylists(
                    youtubePlaylists.filterNot { it.id == playlist.id } + playlist
                )
                val target = Screen.YouTubePlaylistTracks(playlist.id, playlist.title)
                if (nav.last().screen is Screen.YouTubeImportInput) {
                    replaceCurrent(target)
                } else {
                    open(target)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showYouTubeError(e)
            } finally {
                youtubeBusy = null
            }
        }
    }

    fun refreshPlaylist(playlist: YouTubePlaylist) {
        if (youtubeApiKey.isBlank()) {
            showApiKeyNeeded()
            return
        }

        youtubeBusy = "Refreshing playlist…"
        coroutineScope.launch {
            try {
                val updated = YouTubeMusicApi.fetchPlaylist(context, playlist.id, youtubeApiKey)
                saveYouTubePlaylists(
                    youtubePlaylists.map { if (it.id == updated.id) updated else it }
                )

                val topEntry = nav.lastOrNull()
                val topScreen = topEntry?.screen
                if (topScreen is Screen.YouTubePlaylistTracks &&
                    topScreen.playlistId == updated.id &&
                    topScreen.title != updated.title
                ) {
                    val replacement = NavEntry(
                        Screen.YouTubePlaylistTracks(updated.id, updated.title)
                    )
                    replacement.index = topEntry.index
                    replacement.start = topEntry.start
                    nav[nav.lastIndex] = replacement
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showYouTubeError(e)
            } finally {
                youtubeBusy = null
            }
        }
    }

    fun removePlaylist(playlist: YouTubePlaylist) {
        saveYouTubePlaylists(youtubePlaylists.filterNot { it.id == playlist.id })
        while (nav.size > 1) {
            when (val top = nav.last().screen) {
                is Screen.YouTubeRemoveConfirm -> goBack()
                is Screen.YouTubePlaylistTracks -> {
                    if (top.playlistId == playlist.id) goBack()
                    break
                }
                else -> break
            }
        }
    }

    fun saveYouTubeApiKey(key: String) {
        val trimmed = key.trim()
        youtubeApiKey = trimmed
        youtubeStore.apiKey = trimmed
        apiKeyDraft = trimmed
        val goImport = trimmed.isNotBlank() && promptImportAfterKey
        promptImportAfterKey = false
        if (goImport) {
            keyboardVisible = true
            keyboardShift = false
            keyboardSymbols = false
            replaceCurrent(Screen.YouTubeImportInput)
        } else {
            goBack()
        }
    }

    fun pauseLocalForYouTube() {
        if (Player.isPlaying) Player.pause()
    }

    /** Builds a remote [Song] that the player can resolve through YouTube. */
    fun YouTubeTrack.asSong(playlistId: String?): Song = Song(
        id = -kotlin.math.abs(("ytm:$videoId").hashCode().toLong()) - 1L,
        title = title,
        artist = artist,
        album = "YouTube Music",
        durationMs = durationMs,
        albumId = 0L,
        track = position,
        videoId = videoId,
        artworkUrl = thumbnailUrl,
        playlistId = playlistId,
    )

    fun playYouTubeTracks(
        tracks: List<YouTubeTrack>,
        startIndex: Int,
        playlistId: String?,
    ) {
        if (tracks.isEmpty()) return
        val songs = tracks.map { it.asSong(playlistId) }
        Player.play(songs, startIndex.coerceIn(0, songs.lastIndex), shuffle = shuffleEnabled)
        if (nav.last().screen !is Screen.NowPlaying) {
            nav.add(NavEntry(Screen.NowPlaying))
        }
    }

    fun searchYouTube(raw: String) {
        if (youtubeBusy != null) return
        val query = raw.trim()
        if (query.isEmpty()) {
            showNotice(
                title = "Search",
                message = "Type a song, artist, or album first.",
            )
            return
        }
        youtubeBusy = "Searching YouTube Music…"
        coroutineScope.launch {
            try {
                val results = YouTubeStreamClient.search(query)
                youtubeSearchResults = results
                if (results.isEmpty()) {
                    showNotice(
                        title = "Search",
                        message = "No songs found for \"$query\".",
                    )
                } else {
                    val target = Screen.YouTubeSearchResults(query)
                    val top = nav.last().screen
                    if (top is Screen.YouTubeSearchInput ||
                        top is Screen.YouTubeSearchResults
                    ) {
                        replaceCurrent(target)
                    } else {
                        open(target)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showYouTubeError(e)
            } finally {
                youtubeBusy = null
            }
        }
    }

    // Signed-in library -----------------------------------------------------------

    fun isAuthFailure(error: Exception): Boolean {
        if (error is YouTubeAuthException) return true
        val message = error.message.orEmpty()
        return message.contains("session", ignoreCase = true) ||
            message.contains("sign in", ignoreCase = true)
    }

    fun resetAccount() {
        YouTubeAccount.signOut(context)
        accountSignedIn = false
        accountExpired = false
        accountPlaylists = emptyList()
        accountTracks = emptyMap()
    }

    /**
     * Google rejected the saved cookies. Keep the cookies and the loaded
     * playlists: the WebView session may still be usable, so a retry or a
     * fresh sign-in recovers without losing the list on screen. The user only
     * loses the login when they choose Sign Out.
     */
    fun expireAccount() {
        YouTubeAccount.markExpired(context)
        accountSignedIn = false
        accountExpired = true
    }

    fun fetchAccountPlaylists(openAfterLoad: Boolean, clearTracks: Boolean = false) {
        // An "expired" flag alone must not block a retry: the saved cookies may
        // still be valid, and the data layer re-reads fresh WebView cookies
        // before giving up.
        if (!YouTubeAccount.hasSavedSession(context)) {
            accountSignedIn = false
            showNotice(
                title = "Your Playlists",
                message = if (YouTubeAccount.isExpired(context)) {
                    "Your Google session expired. Sign in again to see your playlists."
                } else {
                    "Sign in to YouTube Music to see the playlists in your library."
                },
            )
            return
        }
        youtubeBusy = "Loading your playlists…"
        coroutineScope.launch {
            try {
                var retried = false
                while (true) {
                    try {
                        val loaded = YouTubeAccount.libraryPlaylists(context)
                        YouTubeAccount.clearExpired(context)
                        accountSignedIn = true
                        accountExpired = false
                        accountPlaylists = loaded.sortedBy { it.title.lowercase() }
                        if (clearTracks) accountTracks = emptyMap()
                        if (openAfterLoad && nav.last().screen !is Screen.YouTubeAccountPlaylists) {
                            open(Screen.YouTubeAccountPlaylists)
                        }
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (!retried && isAuthFailure(e) &&
                            YouTubeAccount.refreshFromWebView(context)
                        ) {
                            retried = true
                            continue
                        }
                        if (isAuthFailure(e)) expireAccount()
                        showYouTubeError(e)
                        break
                    }
                }
            } finally {
                youtubeBusy = null
            }
        }
    }

    fun openAccountPlaylist(playlist: YouTubePlaylist) {
        if (accountTracks.containsKey(playlist.id)) {
            open(Screen.YouTubeAccountTracks(playlist.id, playlist.title))
            return
        }
        youtubeBusy = "Loading ${playlist.title}…"
        coroutineScope.launch {
            try {
                var retried = false
                while (true) {
                    try {
                        val tracks = YouTubeAccount.playlistTracks(context, playlist.id)
                        YouTubeAccount.clearExpired(context)
                        accountSignedIn = true
                        accountExpired = false
                        if (tracks.isEmpty()) {
                            showNotice(
                                title = "Your Playlists",
                                message = "\"${playlist.title}\" has no playable tracks.",
                            )
                            break
                        }
                        accountTracks = accountTracks + (playlist.id to tracks)
                        open(Screen.YouTubeAccountTracks(playlist.id, playlist.title))
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (!retried && isAuthFailure(e) &&
                            YouTubeAccount.refreshFromWebView(context)
                        ) {
                            retried = true
                            continue
                        }
                        if (isAuthFailure(e)) expireAccount()
                        showYouTubeError(e)
                        break
                    }
                }
            } finally {
                youtubeBusy = null
            }
        }
    }

    fun signOutAccount() {
        resetAccount()
        while (nav.size > 1) {
            val top = nav.last().screen
            if (top is Screen.YouTubeAccountPlaylists ||
                top is Screen.YouTubeAccountTracks
            ) {
                goBack()
            } else {
                break
            }
        }
    }

    val signInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cookies = result.data?.getStringExtra(YouTubeSignInActivity.EXTRA_COOKIES)
        if (result.resultCode == Activity.RESULT_OK && !cookies.isNullOrBlank()) {
            YouTubeAccount.saveCookies(context, cookies)
            accountSignedIn = true
            accountExpired = false
            accountPlaylists = emptyList()
            accountTracks = emptyMap()
            fetchAccountPlaylists(openAfterLoad = true)
        }
    }

    fun startSignIn() {
        signInLauncher.launch(YouTubeSignInActivity.intent(context))
    }

    fun openYouTubeSongExternally(song: Song) {
        pauseLocalForYouTube()
        val videoId = song.videoId ?: return
        val playlistId = song.playlistId
        if (playlistId != null) {
            YouTubeLinks.openTrack(context, videoId, playlistId)
        } else {
            YouTubeLinks.openVideo(context, videoId)
        }
        Player.clearStreamError()
    }

    // In-app updates --------------------------------------------------------------

    fun updateErrorMessage(error: Exception): String =
        error.message?.takeIf { it.isNotBlank() }
            ?: "Couldn't check for updates. Try again."

    fun checkForUpdate(announce: Boolean) {
        if (updateState is UpdateState.Checking || updateState is UpdateState.Downloading) return
        val previous = updateState
        updateState = UpdateState.Checking
        if (announce) {
            updateBusyDetail = "Checking GitHub"
            updateBusy = "Checking for updates…"
        }
        coroutineScope.launch {
            try {
                val result = AppUpdate.check()
                val ready = previous as? UpdateState.Ready
                val available = result as? UpdateState.Available
                updateState = if (ready != null && available != null &&
                    ready.release.version == available.release.version &&
                    ready.file.exists()
                ) {
                    ready
                } else {
                    result
                }
                Diag.i("Update", "check: $result")
                if (announce) {
                    updateBusy = null
                    if (result is UpdateState.UpToDate) {
                        updateDialog = UpdateDialog.Message(
                            "You're Up to Date",
                            "iPod ${BuildConfig.VERSION_NAME} is the latest version.",
                        )
                    }
                }
            } catch (e: CancellationException) {
                if (announce) updateBusy = null
                throw e
            } catch (e: Exception) {
                Diag.w("Update", "check failed", e)
                if (announce) updateBusy = null
                val message = updateErrorMessage(e)
                updateState = if (announce) UpdateState.Failed(message) else UpdateState.Idle
                if (announce) {
                    updateDialog = UpdateDialog.Message("Update Check Failed", message)
                }
            }
        }
    }

    fun launchInstaller(file: File, release: UpdateRelease) {
        if (!file.exists()) {
            updateState = UpdateState.Available(release)
            updateDialog = UpdateDialog.Message(
                "Update File Missing",
                "The downloaded update is no longer on the device. Download it again.",
            )
            return
        }
        updateDialog = null
        try {
            // Installing over the same package keeps app data intact. Flush
            // the cookie jar and prefs first so nothing pending is lost when
            // Android replaces the process during the update.
            YouTubeAccount.flushForUpdate(context)
            Diag.i("Update", "opening installer for ${release.version}")
            context.startActivity(AppUpdate.installerIntent(context, file))
            updateState = UpdateState.Ready(release, file)
        } catch (e: Exception) {
            Diag.w("Update", "installer failed", e)
            updateDialog = UpdateDialog.Message(
                "Can't Open Installer",
                "The update was downloaded, but Android's installer could not " +
                    "be opened. You can install it manually from GitHub.",
            )
        }
    }

    fun requestInstall(file: File, release: UpdateRelease) {
        if (!AppUpdate.canInstall(context)) {
            waitingForInstallPermission = true
            updateDialog = UpdateDialog.Permission
            return
        }
        launchInstaller(file, release)
    }

    fun downloadUpdate() {
        val release = (updateState as? UpdateState.Available)?.release ?: return
        updateDialog = null
        updateState = UpdateState.Downloading(release, 0)
        updateBusyDetail = "Saving to this device"
        updateBusy = "Downloading update… 0%"
        coroutineScope.launch {
            try {
                val file = AppUpdate.download(context, release) { percent ->
                    withContext(Dispatchers.Main) {
                        updateState = UpdateState.Downloading(release, percent)
                        updateBusy = "Downloading update… $percent%"
                    }
                }
                updateBusy = null
                updateState = UpdateState.Ready(release, file)
                Diag.i("Update", "downloaded ${file.name} (${file.length()} bytes)")
                requestInstall(file, release)
            } catch (e: CancellationException) {
                updateBusy = null
                throw e
            } catch (e: Exception) {
                updateBusy = null
                val message = updateErrorMessage(e)
                updateState = UpdateState.Failed(message)
                updateDialog = UpdateDialog.Message("Update Failed", message)
            }
        }
    }

    fun installReadyUpdate() {
        val ready = updateState as? UpdateState.Ready ?: return
        requestInstall(ready.file, ready.release)
    }

    fun openInstallSettings() {
        waitingForInstallPermission = true
        updateDialog = null
        AppUpdate.openInstallPermissionSettings(context)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && waitingForInstallPermission) {
                waitingForInstallPermission = false
                if (AppUpdate.canInstall(context)) installReadyUpdate()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        AppUpdate.clearDownloads(context)
        checkForUpdate(announce = false)
    }

    val update = UpdateActions(
        state = updateState,
        onCheck = { checkForUpdate(announce = true) },
        onDownload = {
            val available = updateState as? UpdateState.Available
            if (available != null) updateDialog = UpdateDialog.Confirm(available.release)
        },
        onInstall = ::installReadyUpdate,
        onOpenGitHub = {
            val page = when (val state = updateState) {
                is UpdateState.Available -> state.release.pageUrl
                is UpdateState.Downloading -> state.release.pageUrl
                is UpdateState.Ready -> state.release.pageUrl
                else -> "https://github.com/qqqqr250/click-wheel-ipod/releases"
            }
            openUrl(context, page)
        },
    )

    val youtube = YouTubeActions(
        playlists = youtubePlaylists,
        searchResults = youtubeSearchResults,
        hasApiKey = youtubeApiKey.isNotBlank(),
        signedIn = accountSignedIn,
        sessionExpired = accountExpired,
        accountPlaylists = accountPlaylists,
        onImport = {
            if (youtubeApiKey.isBlank()) {
                showApiKeyNeeded()
            } else {
                importLink = ""
                beginInput(Screen.YouTubeImportInput)
            }
        },
        onApiKey = {
            promptImportAfterKey = false
            apiKeyDraft = youtubeApiKey
            beginInput(Screen.YouTubeApiKeyInput)
        },
        onSearch = {
            beginInput(Screen.YouTubeSearchInput)
        },
        onOpenApp = {
            pauseLocalForYouTube()
            YouTubeLinks.openApp(context)
        },
        onOpenPlaylist = { playlist ->
            pauseLocalForYouTube()
            YouTubeLinks.openPlaylist(context, playlist.id)
        },
        onPlayPlaylist = { playlist ->
            playYouTubeTracks(playlist.tracks, 0, playlist.id)
        },
        onPlayTrack = { playlist, track ->
            val index = playlist.tracks.indexOfFirst { it.videoId == track.videoId }
            playYouTubeTracks(playlist.tracks, index.coerceAtLeast(0), playlist.id)
        },
        onPlaySearchResult = { index ->
            playYouTubeTracks(youtubeSearchResults, index, null)
        },
        onRefresh = ::refreshPlaylist,
        onDelete = { open(Screen.YouTubeRemoveConfirm(it)) },
        onSignIn = ::startSignIn,
        onSignOut = ::signOutAccount,
        onOpenAccountPlaylists = {
            if (accountPlaylists.isEmpty()) {
                fetchAccountPlaylists(openAfterLoad = true)
            } else {
                open(Screen.YouTubeAccountPlaylists)
            }
        },
        onRefreshAccountPlaylists = {
            fetchAccountPlaylists(openAfterLoad = false, clearTracks = true)
        },
        onOpenAccountPlaylist = ::openAccountPlaylist,
        onPlayAccountPlaylist = { playlist ->
            playYouTubeTracks(accountTracks[playlist.id].orEmpty(), 0, playlist.id)
        },
        onPlayAccountTrack = { playlist, track ->
            val tracks = accountTracks[playlist.id].orEmpty()
            val index = tracks.indexOfFirst { it.videoId == track.videoId }
            playYouTubeTracks(tracks, index.coerceAtLeast(0), playlist.id)
        },
        onOpenAccountExternal = { playlistId ->
            pauseLocalForYouTube()
            YouTubeLinks.openPlaylist(context, playlistId)
        },
        accountTracks = { id -> accountTracks[id].orEmpty() },
    )

    LaunchedEffect(Unit) {
        Player.streamResolver = { song, forceDirect ->
            YouTubeStreamClient.resolve(
                song.videoId ?: throw YouTubeException("This track has no YouTube id."),
                forceDirect,
            )
        }
    }

    // Debug-only shortcut: `adb shell am start ... --es playVideo <id>` plays a
    // remote track immediately, without driving the click wheel.
    if (BuildConfig.DEBUG && !autoplayVideoId.isNullOrBlank()) {
        LaunchedEffect(autoplayVideoId) {
            Player.play(
                listOf(
                    Song(
                        id = -2L,
                        title = "Debug track",
                        artist = "YouTube Music",
                        album = "YouTube Music",
                        durationMs = 0L,
                        albumId = 0L,
                        track = 0,
                        videoId = autoplayVideoId,
                    )
                ),
                0,
            )
            if (nav.last().screen !is Screen.NowPlaying) nav.add(NavEntry(Screen.NowPlaying))
        }
    }

    LaunchedEffect(Player.streamError) {
        Player.streamError?.let { error ->
            Player.clearStreamError()
            showNotice(
                title = "Can't Play This Track",
                message = error.message,
                confirmLabel = "Open in YouTube Music",
                action = YouTubeNoticeAction.OpenSong(error.song),
            )
        }
    }

    val youtubeSubtitle = if (youtubePlaylists.isNotEmpty()) {
        countLabel(youtubePlaylists.size)
    } else {
        "Search music"
    }

    val currentSong = Player.current

    val rows: List<MenuRow> = if (!granted) {
        buildList {
            add(
                MenuRow(
                    title = "Allow Music Access",
                    subtitle = if (permissionAttempts >= 2) {
                        "Open settings to allow access"
                    } else {
                        "iPod needs your music library"
                    },
                    chevron = true,
                    onClick = {
                        if (permissionAttempts >= 2) {
                            openAppSettings(context)
                        } else {
                            requestPermissions()
                        }
                    },
                )
            )
            add(
                MenuRow(
                    title = "YouTube Music",
                    subtitle = youtubeSubtitle,
                    chevron = true,
                    onClick = { open(Screen.YouTube) },
                )
            )
            add(
                MenuRow(
                    title = "Settings",
                    chevron = true,
                    onClick = { open(Screen.Settings) },
                )
            )
            add(
                MenuRow(
                    title = "Playback Diagnostics",
                    subtitle = if (lastLaunchCrashed) {
                        "Last launch crashed — tap to share"
                    } else {
                        "WebView ${Diag.webViewVersion()}"
                    },
                    chevron = true,
                    onClick = { showDiagnostics = true },
                )
            )
        }
    } else when (screen) {
        Screen.YouTubeSearchInput -> listOf(
            MenuRow(
                title = "Search",
                subtitle = if (searchQuery.isBlank()) {
                    "Type a song, artist or album first"
                } else {
                    "Stream results in the iPod"
                },
                onClick = { searchYouTube(searchQuery) },
            ),
            MenuRow(
                title = "Clear",
                subtitle = if (searchQuery.isEmpty()) "Nothing typed" else "Erase the text",
                onClick = { searchQuery = "" },
            ),
            MenuRow(title = "Cancel", onClick = { goBack() }),
        )

        Screen.YouTubeImportInput -> listOf(
            MenuRow(
                title = "Import",
                subtitle = if (importLink.isBlank()) {
                    "Paste a playlist link first"
                } else {
                    "Load the playlist into the iPod"
                },
                onClick = { importPlaylist(importLink) },
            ),
            MenuRow(
                title = "Clear",
                subtitle = if (importLink.isEmpty()) "Nothing pasted" else "Erase the link",
                onClick = { importLink = "" },
            ),
            MenuRow(title = "Cancel", onClick = { goBack() }),
        )

        Screen.YouTubeApiKeyInput -> listOf(
            MenuRow(
                title = "Save",
                subtitle = if (apiKeyDraft.isBlank()) {
                    "Paste your API key first"
                } else {
                    "Stored only on this device"
                },
                onClick = { saveYouTubeApiKey(apiKeyDraft) },
            ),
            MenuRow(
                title = "Open Google Cloud Console",
                subtitle = "Create a free YouTube Data API v3 key",
                onClick = { YouTubeLinks.openApiConsole(context) },
            ),
            MenuRow(
                title = "Cancel",
                onClick = {
                    promptImportAfterKey = false
                    goBack()
                },
            ),
        )

        is Screen.YouTubeRemoveConfirm -> listOf(
            MenuRow(
                title = "Remove",
                subtitle = "Only from the iPod — YouTube is unchanged",
                onClick = { removePlaylist(screen.playlist) },
            ),
            MenuRow(title = "Cancel", onClick = { goBack() }),
        )

        is Screen.YouTubeNotice -> buildList {
            add(
                MenuRow(
                    title = screen.confirmLabel,
                    onClick = {
                        when (val action = screen.action) {
                            YouTubeNoticeAction.None -> goBack()
                            YouTubeNoticeAction.SetApiKey -> {
                                promptImportAfterKey = true
                                apiKeyDraft = youtubeApiKey
                                keyboardVisible = true
                                keyboardShift = false
                                keyboardSymbols = false
                                replaceCurrent(Screen.YouTubeApiKeyInput)
                            }
                            is YouTubeNoticeAction.OpenSong -> {
                                openYouTubeSongExternally(action.song)
                                goBack()
                            }
                        }
                    },
                )
            )
            if (screen.action != YouTubeNoticeAction.None) {
                add(MenuRow(title = "Cancel", onClick = { goBack() }))
            }
        }

        else -> buildRows(
            screen = screen,
            context = context,
            songs = songList,
            albums = albums,
            artists = artists,
            currentSong = currentSong,
            youtube = youtube,
            update = update,
            deviceColor = deviceColor,
            screenTheme = screenTheme,
            clickSounds = clickSounds,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            sleepTimer = Player.sleepTimer,
            sleepRemainingMs = if (screen == Screen.Settings) {
                Player.sleepRemainingMs
            } else {
                0L
            },
            hapticsEnabled = hapticsEnabled,
            wheelSize = wheelSize,
            wheelSensitivity = wheelSensitivity,
            screenSize = screenSize,
            splitScreen = splitScreen,
            coverFlowStyle = coverFlowStyle,
            immersive = immersive,
            fullScreen = fullScreen,
            open = ::open,
            playQueue = { list, index, shuffle -> playQueue(list, index, shuffle) },
            showDiagnostics = { showDiagnostics = true },
            crashOnLastLaunch = lastLaunchCrashed,
            chooseDeviceColor = ::chooseDeviceColor,
            toggleScreenTheme = ::toggleScreenTheme,
            toggleClickSounds = ::toggleClickSounds,
            toggleShuffle = ::toggleShuffle,
            chooseRepeat = ::chooseRepeat,
            chooseSleepTimer = ::chooseSleepTimer,
            toggleHaptics = ::toggleHaptics,
            chooseWheelSize = ::chooseWheelSize,
            chooseWheelSensitivity = ::chooseWheelSensitivity,
            chooseScreenSize = ::chooseScreenSize,
            toggleSplitScreen = ::toggleSplitScreen,
            chooseCoverFlowStyle = ::chooseCoverFlowStyle,
            toggleImmersive = ::toggleImmersive,
            toggleFullScreen = ::toggleFullScreen,
            showTutorial = { showTutorial = true },
            resetSettings = { showResetDialog = true },
            )
    }

    LaunchedEffect(rows.size, screen) {
        if (rows.isEmpty()) {
            entry.index = 0
            entry.start = 0
        } else if (entry.index >= rows.size) {
            entry.index = rows.size - 1
            entry.start = (entry.index - VISIBLE_ROWS + 1).coerceAtLeast(0)
        }
    }

    var volumeAccumulator by remember { mutableFloatStateOf(0f) }

    val onScroll: (Int) -> Unit = { steps ->
        if (screen is Screen.CoverFlow && albums.isNotEmpty()) {
            entry.index = (entry.index + steps).coerceIn(0, albums.lastIndex)
        } else if (screen !is Screen.NowPlaying && rows.isNotEmpty()) {
            entry.index = (entry.index + steps).coerceIn(0, rows.size - 1)
            if (entry.index < entry.start) {
                entry.start = entry.index
            } else if (entry.index >= entry.start + VISIBLE_ROWS) {
                entry.start = entry.index - VISIBLE_ROWS + 1
            }
        }
    }

    val onTurn: (Float) -> Unit = { degrees ->
        if (screen is Screen.NowPlaying) {
            volumeAccumulator += degrees
            while (volumeAccumulator >= 14f) {
                adjustVolume(context, 1)
                volumeAccumulator -= 14f
            }
            while (volumeAccumulator <= -14f) {
                adjustVolume(context, -1)
                volumeAccumulator += 14f
            }
        }
    }

    val onSelect: () -> Unit = {
        if (screen is Screen.CoverFlow) {
            albums.getOrNull(entry.index)?.let { open(Screen.AlbumSongs(it)) }
        } else {
            rows.getOrNull(entry.index)?.onClick?.invoke()
        }
    }

    val onMenu: () -> Unit = {
        goBack()
    }

    val onPlayPause: () -> Unit = {
        if (Player.current == null) {
            if (songList.isNotEmpty()) playQueue(songList, 0) else
                if (!granted) requestPermissions()
        } else {
            Player.toggle()
        }
    }

    // System back behaves like the MENU button while inside a menu.
    androidx.activity.compose.BackHandler(enabled = nav.size > 1) {
        goBack()
    }

    Box(Modifier.fillMaxSize().background(IpodColors.Backdrop)) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(
                    horizontal = if (fullScreen) 0.dp else 14.dp,
                    vertical = if (fullScreen) 0.dp else 10.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val deviceWidth = if (fullScreen) {
                    maxWidth
                } else {
                    min(maxWidth.value, maxHeight.value * 0.60f).dp
                }
                val deviceHeight = if (fullScreen) maxHeight else deviceWidth / 0.60f

                IpodBody(
                    modifier = Modifier.width(deviceWidth).height(deviceHeight),
                    fillScreen = fullScreen,
                    screenScale = screenSize.scale,
                    screenContent = {
                        val busy = youtubeBusy
                        // Searching keeps the search screen on display and shows
                        // a small spinner under the query instead of replacing
                        // the whole display.
                        if (busy != null && screen != Screen.YouTubeSearchInput) {
                            IpodBusyScreen(
                                title = titleFor(screen),
                                message = busy,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else when (screen) {
                            is Screen.NowPlaying ->
                                IpodNowPlayingScreen(Modifier.fillMaxSize())

                            is Screen.CoverFlow ->
                                IpodCoverFlowScreen(
                                    albums = albums,
                                    selectedIndex = entry.index,
                                    style = coverFlowStyle,
                                    modifier = Modifier.fillMaxSize(),
                                )

                            Screen.YouTubeSearchInput -> IpodInputScreen(
                                title = "Search",
                                value = searchQuery,
                                placeholder = "Song or artist",
                                hint = if (keyboardVisible) {
                                    "Tap keys, then Done to pick Search."
                                } else {
                                    "Use the wheel to pick Search, or tap the field to type."
                                },
                                busyMessage = busy,
                                keyboardVisible = keyboardVisible,
                                shift = keyboardShift,
                                symbols = keyboardSymbols,
                                rows = rows,
                                selectedIndex = entry.index,
                                onValueChange = { searchQuery = it },
                                onBackspace = { searchQuery = searchQuery.dropLast(1) },
                                onToggleShift = { keyboardShift = !keyboardShift },
                                onToggleSymbols = { keyboardSymbols = !keyboardSymbols },
                                onShowKeyboard = { keyboardVisible = true },
                                onDone = { keyboardVisible = false },
                                modifier = Modifier.fillMaxSize(),
                            )

                            Screen.YouTubeImportInput -> IpodInputScreen(
                                title = titleFor(screen),
                                value = importLink,
                                placeholder = "…/playlist?list=PL…",
                                hint = if (keyboardVisible) {
                                    "Tap keys, then Done to pick Import."
                                } else {
                                    "Use the wheel to pick Import, or tap the field to type."
                                },
                                keyboardVisible = keyboardVisible,
                                shift = keyboardShift,
                                symbols = keyboardSymbols,
                                rows = rows,
                                selectedIndex = entry.index,
                                onValueChange = { importLink = it },
                                onBackspace = { importLink = importLink.dropLast(1) },
                                onToggleShift = { keyboardShift = !keyboardShift },
                                onToggleSymbols = { keyboardSymbols = !keyboardSymbols },
                                onShowKeyboard = { keyboardVisible = true },
                                onDone = { keyboardVisible = false },
                                modifier = Modifier.fillMaxSize(),
                            )

                            Screen.YouTubeApiKeyInput -> IpodInputScreen(
                                title = titleFor(screen),
                                value = apiKeyDraft,
                                placeholder = "AIza…",
                                hint = if (keyboardVisible) {
                                    "Tap keys, then Done to pick Save."
                                } else {
                                    "Use the wheel to pick Save, or tap the field to type."
                                },
                                keyboardVisible = keyboardVisible,
                                shift = keyboardShift,
                                symbols = keyboardSymbols,
                                rows = rows,
                                selectedIndex = entry.index,
                                onValueChange = { apiKeyDraft = it },
                                onBackspace = { apiKeyDraft = apiKeyDraft.dropLast(1) },
                                onToggleShift = { keyboardShift = !keyboardShift },
                                onToggleSymbols = { keyboardSymbols = !keyboardSymbols },
                                onShowKeyboard = { keyboardVisible = true },
                                onDone = { keyboardVisible = false },
                                modifier = Modifier.fillMaxSize(),
                            )

                            else -> {
                                val header: (@Composable (Dp) -> Unit)? = when (screen) {
                                    is Screen.YouTubeRemoveConfirm -> { h ->
                                        IpodMessageHeader(
                                            message = "\"${screen.playlist.title}\" will be " +
                                                "removed from the iPod. Nothing is deleted " +
                                                "from YouTube.",
                                            height = h,
                                        )
                                    }

                                    is Screen.YouTubeNotice -> { h ->
                                        IpodMessageHeader(message = screen.message, height = h)
                                    }

                                    else -> null
                                }
                                IpodMenuScreen(
                                    title = titleFor(screen),
                                    rows = rows,
                                    selectedIndex = entry.index,
                                    startIndex = entry.start,
                                    splitScreen = splitScreen,
                                    modifier = Modifier.fillMaxSize(),
                                    header = header,
                                    headerFraction = 0.42f,
                                )
                            }
                        }
                    },
                    wheelContent = { baseWheelSize ->
                        ClickWheel(
                            size = baseWheelSize * wheelSize.scale,
                            hapticsEnabled = hapticsEnabled,
                            tickDegrees = wheelSensitivity.tickDegrees,
                            onTurn = onTurn,
                            onScroll = onScroll,
                            onMenu = onMenu,
                            onSelect = onSelect,
                            onPrevious = { if (Player.current != null) Player.previous() },
                            onNext = { if (Player.current != null) Player.next() },
                            onPlayPause = onPlayPause,
                        )
                    },
                )
            }
        }

        if (showDiagnostics) {
            DiagnosticsDialog(onDismiss = { showDiagnostics = false })
        }

        updateBusy?.let { message ->
            UpdateProgressDialog(message = message, detail = updateBusyDetail)
        }

        UpdateDialogHost(
            dialog = updateDialog,
            onDismiss = {
                waitingForInstallPermission = false
                updateDialog = null
            },
            onConfirmDownload = ::downloadUpdate,
            onOpenSettings = ::openInstallSettings,
        )

        if (showTutorial) {
            TutorialOverlay(onDone = ::finishTutorial)
        }

        if (showResetDialog) {
            AlertDialog(
                onDismissRequest = { showResetDialog = false },
                title = { Text("Reset settings?") },
                text = {
                    Text(
                        "Device colour, screen theme, wheel options and playback " +
                            "settings return to their defaults. Your music and " +
                            "YouTube Music sign-in are not affected."
                    )
                },
                confirmButton = {
                    TextButton(onClick = ::resetSettings) {
                        Text("Reset", color = IpodColors.SelectBottom)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showResetDialog = false }) {
                        Text("Cancel", color = IpodColors.ScreenDim)
                    }
                },
                containerColor = IpodColors.ScreenBg,
                titleContentColor = IpodColors.ScreenText,
                textContentColor = IpodColors.ScreenDim,
            )
        }
    }
}

@Composable
private fun IpodBody(
    modifier: Modifier = Modifier,
    fillScreen: Boolean = false,
    screenScale: Float = 1f,
    screenContent: @Composable () -> Unit,
    wheelContent: @Composable (androidx.compose.ui.unit.Dp) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxHeight
        val corner = w * 0.09f
        val shape = RoundedCornerShape(corner)
        // On a tall display, keep the screen's classic aspect ratio (scaled
        // with the width) and let the wheel use the extra height, instead of
        // stretching the screen into a tall rectangle. Screen Size scales the
        // display and the menus drawn inside it.
        val baseScreenHeight = if (fillScreen) {
            min((h * 0.405f).value, (w * 0.675f).value)
        } else {
            (h * 0.405f).value
        }
        val screenHeight = (baseScreenHeight * screenScale).dp
        val baseSide = if (fillScreen) 0.055f else 0.075f
        val sideFraction = (baseSide - 0.11f * (screenScale - 1f))
            .coerceIn(0.02f, 0.10f)
        val sidePad = (w.value * sideFraction).dp
        val wheelArea = h - screenHeight - h * 0.066f
        val wheelSize = if (fillScreen) {
            min((w * 0.86f).value, wheelArea.value * 0.82f).dp
        } else {
            min((w * 0.795f).value, wheelArea.value * 0.90f).dp
        }

        Box(
            Modifier
                .fillMaxSize()
                .shadow(elevation = w * 0.03f, shape = shape)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        0f to IpodColors.BodyTop,
                        0.55f to IpodColors.BodyMid,
                        1f to IpodColors.BodyBottom,
                    )
                )
        ) {
            // Top glass highlight
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(h * 0.0025f)
                    .background(Brush.horizontalGradient(listOf(
                        androidx.compose.ui.graphics.Color.Transparent,
                        androidx.compose.ui.graphics.Color(0x88FFFFFF),
                        androidx.compose.ui.graphics.Color.Transparent,
                    )))
            )

            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = sidePad, vertical = h * 0.033f)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(screenHeight)
                        .clip(RoundedCornerShape(w * 0.022f))
                        .background(IpodColors.Bezel)
                        .padding(w * 0.013f)
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(w * 0.008f))
                            .background(IpodColors.ScreenBg)
                    ) {
                        screenContent()
                    }
                }

                Box(
                    Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    wheelContent(wheelSize)
                }
            }
        }
    }
}

private fun buildRows(
    screen: Screen,
    context: Context,
    songs: List<Song>,
    albums: List<Album>,
    artists: List<String>,
    currentSong: Song?,
    youtube: YouTubeActions,
    update: UpdateActions,
    deviceColor: DeviceColor,
    screenTheme: ScreenTheme,
    clickSounds: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    sleepTimer: SleepTimerOption,
    sleepRemainingMs: Long,
    hapticsEnabled: Boolean,
    wheelSize: WheelSize,
    wheelSensitivity: WheelSensitivity,
    screenSize: ScreenSize,
    splitScreen: Boolean,
    coverFlowStyle: CoverFlowStyle,
    immersive: Boolean,
    fullScreen: Boolean,
    open: (Screen) -> Unit,
    playQueue: (List<Song>, Int, Boolean) -> Unit,
    showDiagnostics: () -> Unit,
    crashOnLastLaunch: Boolean,
    chooseDeviceColor: (DeviceColor) -> Unit,
    toggleScreenTheme: () -> Unit,
    toggleClickSounds: () -> Unit,
    toggleShuffle: () -> Unit,
    chooseRepeat: (RepeatMode) -> Unit,
    chooseSleepTimer: (SleepTimerOption) -> Unit,
    toggleHaptics: () -> Unit,
    chooseWheelSize: (WheelSize) -> Unit,
    chooseWheelSensitivity: (WheelSensitivity) -> Unit,
    chooseScreenSize: (ScreenSize) -> Unit,
    toggleSplitScreen: () -> Unit,
    chooseCoverFlowStyle: (CoverFlowStyle) -> Unit,
    toggleImmersive: () -> Unit,
    toggleFullScreen: () -> Unit,
    showTutorial: () -> Unit,
    resetSettings: () -> Unit,
): List<MenuRow> = when (screen) {
    Screen.Home -> buildList {
        add(MenuRow("Music", chevron = true, onClick = { open(Screen.Music) }))
        add(
            MenuRow(
                title = "YouTube Music",
                subtitle = when {
                    youtube.signedIn -> "Signed in"
                    youtube.sessionExpired -> "Sign in again"
                    youtube.playlists.isNotEmpty() -> countLabel(youtube.playlists.size)
                    else -> "Search music"
                },
                chevron = true,
                onClick = { open(Screen.YouTube) },
            )
        )
        if (songs.isNotEmpty()) {
            add(MenuRow("Shuffle Songs", onClick = { playQueue(songs, 0, true) }))
        }
        if (currentSong != null) {
            add(
                MenuRow(
                    "Now Playing",
                    subtitle = currentSong.title,
                    chevron = true,
                    art = currentSong,
                    onClick = { open(Screen.NowPlaying) },
                )
            )
        }
        add(MenuRow("Settings", chevron = true, onClick = { open(Screen.Settings) }))
        if (update.state is UpdateState.Available ||
            update.state is UpdateState.Downloading ||
            update.state is UpdateState.Ready
        ) {
            add(
                MenuRow(
                    title = "Software Update",
                    subtitle = updateSubtitle(update.state),
                    chevron = true,
                    onClick = { open(Screen.Update) },
                )
            )
        }
    }

    Screen.Music -> buildList {
        add(
            MenuRow(
                "Cover Flow",
                subtitle = countLabel(albums.size),
                chevron = true,
                onClick = { open(Screen.CoverFlow) },
            )
        )
        add(MenuRow("Songs", subtitle = countLabel(songs.size), chevron = true, onClick = { open(Screen.Songs) }))
        add(MenuRow("Artists", subtitle = countLabel(artists.size), chevron = true, onClick = { open(Screen.Artists) }))
        add(MenuRow("Albums", subtitle = countLabel(albums.size), chevron = true, onClick = { open(Screen.Albums) }))
    }

    Screen.CoverFlow -> emptyList()

    Screen.Songs ->
        if (songs.isEmpty()) listOf(MenuRow("No songs found"))
        else songs.mapIndexed { i, song ->
            MenuRow(
                song.title,
                subtitle = song.artist,
                art = song,
                onClick = { playQueue(songs, i, false) },
            )
        }

    Screen.Albums ->
        if (albums.isEmpty()) listOf(MenuRow("No albums found"))
        else albums.map { album ->
            MenuRow(
                album.title,
                subtitle = album.artist,
                chevron = true,
                art = album.songs.firstOrNull(),
                onClick = { open(Screen.AlbumSongs(album)) },
            )
        }

    is Screen.AlbumSongs ->
        if (screen.album.songs.isEmpty()) listOf(MenuRow("No songs found"))
        else screen.album.songs.mapIndexed { i, song ->
            MenuRow(
                song.title,
                subtitle = song.artist,
                art = song,
                onClick = { playQueue(screen.album.songs, i, false) },
            )
        }

    Screen.Artists ->
        if (artists.isEmpty()) listOf(MenuRow("No artists found"))
        else artists.map { artist ->
            MenuRow(
                artist,
                subtitle = countLabel(songs.count { it.artist == artist }),
                chevron = true,
                art = songs.firstOrNull { it.artist == artist },
                onClick = { open(Screen.ArtistSongs(artist)) },
            )
        }

    is Screen.ArtistSongs -> {
        val list = songs.filter { it.artist == screen.artist }
        if (list.isEmpty()) listOf(MenuRow("No songs found"))
        else list.mapIndexed { i, song ->
            MenuRow(
                song.title,
                subtitle = song.album,
                art = song,
                onClick = { playQueue(list, i, false) },
            )
        }
    }

    Screen.YouTube -> buildList {
        add(
            MenuRow(
                title = "Search",
                subtitle = "Stream in the iPod",
                chevron = true,
                onClick = youtube.onSearch,
            )
        )
        add(
            MenuRow(
                title = "Your Playlists",
                subtitle = when {
                    !youtube.signedIn && youtube.sessionExpired ->
                        "Sign in again"
                    !youtube.signedIn -> "Sign in to your Google account"
                    youtube.accountPlaylists.isNotEmpty() ->
                        countLabel(youtube.accountPlaylists.size)
                    else -> "From YouTube Music"
                },
                chevron = true,
                onClick = if (youtube.signedIn) {
                    youtube.onOpenAccountPlaylists
                } else {
                    youtube.onSignIn
                },
            )
        )
        if (youtube.playlists.isNotEmpty()) {
            add(
                MenuRow(
                    title = "Imported Playlists",
                    subtitle = countLabel(youtube.playlists.size),
                    chevron = true,
                    onClick = { open(Screen.YouTubePlaylists) },
                )
            )
        }
    }

    Screen.YouTubePlaylists -> buildList {
        if (youtube.playlists.isEmpty()) {
            add(MenuRow("No playlists"))
        } else {
            youtube.playlists.forEach { playlist ->
                val subtitle = if (playlist.channelTitle.isBlank()) {
                    countLabel(playlist.tracks.size)
                } else {
                    "${playlist.channelTitle} · ${countLabel(playlist.tracks.size)}"
                }
                add(
                    MenuRow(
                        title = playlist.title,
                        subtitle = subtitle,
                        chevron = true,
                        onClick = { youtube.onOpenPlaylist(playlist) },
                    )
                )
            }
        }
    }

    is Screen.YouTubePlaylistTracks -> {
        val playlist = youtube.playlists.firstOrNull { it.id == screen.playlistId }
        if (playlist == null) {
            listOf(
                MenuRow("Playlist not found", subtitle = "It may have been removed"),
            )
        } else {
            buildList {
                add(
                    MenuRow(
                        title = "Play All",
                        subtitle = "Stream in the iPod",
                        onClick = { youtube.onPlayPlaylist(playlist) },
                    )
                )
                add(
                    MenuRow(
                        title = "Refresh",
                        subtitle = "Update from YouTube",
                        onClick = { youtube.onRefresh(playlist) },
                    )
                )
                add(
                    MenuRow(
                        title = "Remove",
                        onClick = { youtube.onDelete(playlist) },
                    )
                )
                add(
                    MenuRow(
                        title = "Open in YouTube Music",
                        subtitle = "Play in the official app",
                        onClick = { youtube.onOpenPlaylist(playlist) },
                    )
                )
                if (playlist.tracks.isEmpty()) {
                    add(MenuRow("No tracks available"))
                } else {
                    playlist.tracks.forEach { track ->
                        add(
                            MenuRow(
                                title = track.title,
                                subtitle = track.artist,
                                onClick = { youtube.onPlayTrack(playlist, track) },
                            )
                        )
                    }
                }
            }
        }
    }

    Screen.YouTubeAccountPlaylists -> buildList {
        if (!youtube.signedIn) {
            add(
                MenuRow(
                    title = "Sign In",
                    subtitle = if (youtube.sessionExpired) {
                        "Session expired — sign in again"
                    } else {
                        "Sign in to YouTube Music"
                    },
                    chevron = true,
                    onClick = youtube.onSignIn,
                )
            )
        }
        add(
            MenuRow(
                title = "Refresh",
                subtitle = "Reload from YouTube Music",
                onClick = youtube.onRefreshAccountPlaylists,
            )
        )
        add(
            MenuRow(
                title = "Sign Out",
                subtitle = "Remove the saved Google session",
                onClick = youtube.onSignOut,
            )
        )
        if (youtube.accountPlaylists.isEmpty()) {
            add(MenuRow("No playlists", subtitle = "Create playlists in YouTube Music"))
        } else {
            youtube.accountPlaylists.forEach { playlist ->
                add(
                    MenuRow(
                        title = playlist.title,
                        subtitle = playlist.channelTitle.ifBlank { "Playlist" },
                        chevron = true,
                        onClick = { youtube.onOpenAccountPlaylist(playlist) },
                    )
                )
            }
        }
    }

    is Screen.YouTubeAccountTracks -> {
        val playlist = youtube.accountPlaylists
            .firstOrNull { it.id == screen.playlistId }
        val tracks = youtube.accountTracks(screen.playlistId)
        buildList {
            add(
                MenuRow(
                    title = "Play All",
                    subtitle = "Stream in the iPod",
                    onClick = { playlist?.let { youtube.onPlayAccountPlaylist(it) } },
                )
            )
            add(
                MenuRow(
                    title = "Open in YouTube Music",
                    subtitle = "Play in the official app",
                    onClick = { youtube.onOpenAccountExternal(screen.playlistId) },
                )
            )
            if (tracks.isEmpty()) {
                add(MenuRow("Loading…"))
            } else {
                tracks.forEach { track ->
                    add(
                        MenuRow(
                            title = track.title,
                            subtitle = track.artist,
                            onClick = {
                                playlist?.let { youtube.onPlayAccountTrack(it, track) }
                            },
                        )
                    )
                }
            }
        }
    }

    is Screen.YouTubeSearchResults -> buildList {
        add(MenuRow("Search Again", subtitle = "New search", chevron = true, onClick = youtube.onSearch))
        if (youtube.searchResults.isEmpty()) {
            add(MenuRow("No songs found"))
        } else {
            youtube.searchResults.forEachIndexed { index, track ->
                add(
                    MenuRow(
                        title = track.title,
                        subtitle = track.artist,
                        onClick = { youtube.onPlaySearchResult(index) },
                    )
                )
            }
        }
    }

    Screen.Settings -> buildList {
        add(
            MenuRow(
                title = "Shuffle",
                subtitle = if (shuffleEnabled) "Songs" else "Off",
                check = shuffleEnabled,
                help = "Shuffles the queue whenever you start music. " +
                    "Shuffle Songs on the main menu always shuffles.",
                onClick = toggleShuffle,
            )
        )
        add(
            MenuRow(
                title = "Repeat",
                subtitle = repeatMode.label,
                chevron = true,
                help = "Repeat All keeps the queue going after the last track. " +
                    "Repeat One plays the current song again.",
                onClick = { open(Screen.RepeatScreen) },
            )
        )
        add(
            MenuRow(
                title = "Sleep Timer",
                subtitle = when {
                    sleepTimer == SleepTimerOption.Off -> "Off"
                    sleepTimer == SleepTimerOption.EndOfTrack -> "End of track"
                    else -> "${sleepTimer.label} · ${sleepCountdown(sleepRemainingMs)}"
                },
                chevron = true,
                help = "Stops playback after a set time, or when the current " +
                    "song ends. The countdown keeps running in the background.",
                onClick = { open(Screen.SleepTimerScreen) },
            )
        )
        add(
            MenuRow(
                title = "Cover Flow",
                subtitle = coverFlowStyle.label,
                chevron = true,
                help = "Original shows the classic angled row. Big fills more " +
                    "of the screen with the current cover.",
                onClick = { open(Screen.CoverFlowStyleScreen) },
            )
        )
        add(
            MenuRow(
                title = "Device Color",
                subtitle = deviceColor.label,
                chevron = true,
                swatch = deviceColor.swatch,
                help = "Changes the colour of the iPod body. The wheel and " +
                    "trim follow the same finish.",
                onClick = { open(Screen.DeviceColors) },
            )
        )
        add(
            MenuRow(
                title = "Screen Theme",
                subtitle = screenTheme.label,
                help = "Switches the screen between the classic light look and " +
                    "a dim dark theme.",
                onClick = toggleScreenTheme,
            )
        )
        add(
            MenuRow(
                title = "Screen Size",
                subtitle = screenSize.label,
                chevron = true,
                help = "Makes the iPod's screen and the menus inside it smaller " +
                    "or larger. Large is easier to read; Small fits more " +
                    "rows and gives the wheel more room.",
                onClick = { open(Screen.ScreenSizeScreen) },
            )
        )
        add(
            MenuRow(
                title = "Click Wheel Size",
                subtitle = wheelSize.label,
                chevron = true,
                help = "Makes the wheel smaller or larger. Large is easier to " +
                    "reach; Small leaves more room around the body.",
                onClick = { open(Screen.WheelSizeScreen) },
            )
        )
        add(
            MenuRow(
                title = "Wheel Sensitivity",
                subtitle = wheelSensitivity.label,
                chevron = true,
                help = "How far the wheel must turn to move one row. High " +
                    "scrolls faster with a shorter turn.",
                onClick = { open(Screen.WheelSensitivityScreen) },
            )
        )
        add(
            MenuRow(
                title = "Click Wheel Sounds",
                subtitle = if (clickSounds) "On" else "Off",
                help = "Plays the little mechanical tick as you turn the wheel " +
                    "and press its buttons.",
                onClick = toggleClickSounds,
            )
        )
        add(
            MenuRow(
                title = "Vibrate",
                subtitle = if (hapticsEnabled) "On" else "Off",
                help = "Gives a short vibration as you scroll and press the wheel.",
                onClick = toggleHaptics,
            )
        )
        add(
            MenuRow(
                title = "Split Screen",
                subtitle = if (splitScreen) "On" else "Off",
                help = "Shows artwork, or a description of the highlighted " +
                    "setting, in a panel beside the menu.",
                onClick = toggleSplitScreen,
            )
        )
        add(
            MenuRow(
                title = "Immersive Mode",
                subtitle = if (immersive) "On" else "Off",
                help = "Hides the Android status and navigation bars so the " +
                    "iPod fills the screen. Swipe to bring them back.",
                onClick = toggleImmersive,
            )
        )
        add(
            MenuRow(
                title = "Full Screen",
                subtitle = if (fullScreen) "On" else "Off",
                help = "Stretches the iPod body to the edges of the display. " +
                    "Turn it off to keep the classic proportions with a " +
                    "backdrop around the body.",
                onClick = toggleFullScreen,
            )
        )
        add(
            MenuRow(
                title = "Show Tutorial",
                chevron = true,
                help = "A short guide to the wheel, menus and Now Playing screen.",
                onClick = showTutorial,
            )
        )
        add(MenuRow("Songs", subtitle = songs.size.toString()))
        add(MenuRow("Albums", subtitle = albums.size.toString()))
        add(MenuRow("Artists", subtitle = artists.size.toString()))
        add(
            MenuRow(
                title = "Playback Diagnostics",
                subtitle = if (crashOnLastLaunch) {
                    "Last launch crashed — tap to share"
                } else {
                    "WebView ${Diag.webViewVersion()}"
                },
                chevron = true,
                onClick = showDiagnostics,
            )
        )
        add(
            MenuRow(
                title = "Software Update",
                subtitle = updateSubtitle(update.state),
                chevron = true,
                help = "Checks GitHub for a newer version and installs it in " +
                    "place. Settings, playlists and Google sign-in are kept.",
                onClick = { open(Screen.Update) },
            )
        )
        add(
            MenuRow(
                title = "About",
                subtitle = "Version ${BuildConfig.VERSION_NAME}",
                chevron = true,
                onClick = { open(Screen.About) },
            )
        )
        add(
            MenuRow(
                title = "Reset Settings",
                chevron = true,
                onClick = resetSettings,
            )
        )
    }

    Screen.DeviceColors -> DeviceColor.entries.map { color ->
        MenuRow(
            title = color.label,
            subtitle = if (color == deviceColor) "Selected" else null,
            check = color == deviceColor,
            swatch = color.swatch,
            onClick = { chooseDeviceColor(color) },
        )
    }

    Screen.RepeatScreen -> RepeatMode.entries.map { mode ->
        MenuRow(
            title = mode.label,
            subtitle = if (mode == repeatMode) "Selected" else null,
            check = mode == repeatMode,
            help = when (mode) {
                RepeatMode.Off -> "Stop at the end of the queue."
                RepeatMode.All -> "Start the queue again after the last song."
                RepeatMode.One -> "Play the current song over and over."
            },
            onClick = { chooseRepeat(mode) },
        )
    }

    Screen.SleepTimerScreen -> SleepTimerOption.entries.map { option ->
        MenuRow(
            title = option.label,
            subtitle = if (option == sleepTimer) "Selected" else null,
            check = option == sleepTimer,
            help = when (option) {
                SleepTimerOption.Off -> "No sleep timer. Playback continues normally."
                SleepTimerOption.EndOfTrack -> "Pause when the current song finishes."
                else -> "Pause playback automatically after ${option.label}."
            },
            onClick = { chooseSleepTimer(option) },
        )
    }

    Screen.ScreenSizeScreen -> ScreenSize.entries.map { size ->
        MenuRow(
            title = size.label,
            subtitle = if (size == screenSize) "Selected" else null,
            check = size == screenSize,
            help = when (size) {
                ScreenSize.Small -> "A compact screen with smaller text and more room for the wheel."
                ScreenSize.Medium -> "The standard iPod screen."
                ScreenSize.Large -> "A bigger screen with larger, easier-to-read text."
            },
            onClick = { chooseScreenSize(size) },
        )
    }

    Screen.WheelSizeScreen -> WheelSize.entries.map { size ->
        MenuRow(
            title = size.label,
            subtitle = if (size == wheelSize) "Selected" else null,
            check = size == wheelSize,
            help = when (size) {
                WheelSize.Small -> "A compact wheel with more body around it."
                WheelSize.Medium -> "The standard iPod wheel."
                WheelSize.Large -> "A larger wheel that is easier to reach."
            },
            onClick = { chooseWheelSize(size) },
        )
    }

    Screen.WheelSensitivityScreen -> WheelSensitivity.entries.map { level ->
        MenuRow(
            title = level.label,
            subtitle = if (level == wheelSensitivity) "Selected" else null,
            check = level == wheelSensitivity,
            help = when (level) {
                WheelSensitivity.Low -> "Needs a longer turn for each row."
                WheelSensitivity.Medium -> "The standard iPod feel."
                WheelSensitivity.High -> "A short turn moves quickly through lists."
            },
            onClick = { chooseWheelSensitivity(level) },
        )
    }

    Screen.CoverFlowStyleScreen -> CoverFlowStyle.entries.map { style ->
        MenuRow(
            title = style.label,
            subtitle = if (style == coverFlowStyle) "Selected" else null,
            check = style == coverFlowStyle,
            help = when (style) {
                CoverFlowStyle.Original -> "The classic row of angled covers."
                CoverFlowStyle.Big -> "A larger cover with fewer neighbours."
            },
            onClick = { chooseCoverFlowStyle(style) },
        )
    }

    Screen.About -> buildList {
        add(MenuRow("iPod for Android", subtitle = "Version ${BuildConfig.VERSION_NAME}"))
        add(
            MenuRow(
                "Source Code",
                subtitle = "github.com/qqqqr250/click-wheel-ipod",
                chevron = true,
                onClick = {
                    openUrl(context, "https://github.com/qqqqr250/click-wheel-ipod")
                },
            )
        )
        add(
            MenuRow(
                "License",
                subtitle = "MIT",
                chevron = true,
                onClick = {
                    openUrl(
                        context,
                        "https://github.com/qqqqr250/click-wheel-ipod/blob/main/LICENSE",
                    )
                },
            )
        )
        add(MenuRow("Built with", subtitle = "Kotlin and Jetpack Compose"))
        add(MenuRow("Music", subtitle = "Device library and YouTube Music"))
        add(MenuRow("Disclaimer", subtitle = "Not affiliated with Apple"))
    }

    Screen.Update -> buildList {
        add(MenuRow("Installed Version", subtitle = BuildConfig.VERSION_NAME))
        when (val state = update.state) {
            UpdateState.Idle -> add(
                MenuRow(
                    title = "Check for Updates",
                    subtitle = "Look for a newer version",
                    chevron = true,
                    onClick = update.onCheck,
                )
            )

            UpdateState.Checking -> add(
                MenuRow("Checking for Updates…", subtitle = "Talking to GitHub")
            )

            UpdateState.UpToDate -> {
                add(
                    MenuRow(
                        title = "Up to Date",
                        subtitle = "Version ${BuildConfig.VERSION_NAME} is the latest",
                    )
                )
                add(
                    MenuRow(
                        title = "Check Again",
                        subtitle = "Look for a newer version",
                        chevron = true,
                        onClick = update.onCheck,
                    )
                )
            }

            is UpdateState.Available -> {
                val size = formatUpdateSize(state.release.sizeBytes)
                add(
                    MenuRow(
                        title = "Download & Install",
                        subtitle = if (size.isEmpty()) {
                            "Version ${state.release.version}"
                        } else {
                            "Version ${state.release.version} · $size"
                        },
                        chevron = true,
                        onClick = update.onDownload,
                    )
                )
                add(
                    MenuRow(
                        title = "Check Again",
                        subtitle = "Look for a newer version",
                        chevron = true,
                        onClick = update.onCheck,
                    )
                )
            }

            is UpdateState.Downloading -> add(
                MenuRow(
                    title = "Downloading ${state.release.version}…",
                    subtitle = "${state.percent}%",
                )
            )

            is UpdateState.Ready -> add(
                MenuRow(
                    title = "Install Update ${state.release.version}",
                    subtitle = "Downloaded — tap to open the installer",
                    chevron = true,
                    onClick = update.onInstall,
                )
            )

            is UpdateState.Failed -> add(
                MenuRow(
                    title = "Check Again",
                    subtitle = "Last check failed — tap to retry",
                    chevron = true,
                    onClick = update.onCheck,
                )
            )
        }
        add(
            MenuRow(
                title = "Open on GitHub",
                subtitle = "Releases page",
                chevron = true,
                onClick = update.onOpenGitHub,
            )
        )
        add(
            MenuRow(
                title = "Your Data",
                subtitle = "Settings and sign-in are kept",
                help = "Updates install over the existing app, so your " +
                    "settings, playlists and Google sign-in stay on this device.",
            )
        )
    }

    Screen.NowPlaying -> emptyList()

    else -> emptyList()
}

private fun updateSubtitle(state: UpdateState): String = when (state) {
    UpdateState.Idle -> "Check for updates"
    UpdateState.Checking -> "Checking…"
    UpdateState.UpToDate -> "Up to date"
    is UpdateState.Available -> "Version ${state.release.version} available"
    is UpdateState.Downloading -> "Downloading ${state.percent}%"
    is UpdateState.Ready -> "Ready to install ${state.release.version}"
    is UpdateState.Failed -> "Check failed — tap to retry"
}

private fun openUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

private fun countLabel(count: Int): String = when (count) {
    0 -> "None"
    1 -> "1 item"
    else -> "$count items"
}

private fun sleepCountdown(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(java.util.Locale.US, "%d:%02d", total / 60, total % 60)
}

private fun adjustVolume(context: Context, direction: Int) {
    val audioManager = context.getSystemService(AudioManager::class.java) ?: return
    audioManager.adjustStreamVolume(
        AudioManager.STREAM_MUSIC,
        if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
        AudioManager.FLAG_SHOW_UI,
    )
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
