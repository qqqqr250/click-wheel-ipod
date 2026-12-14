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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ipod.player.BuildConfig
import com.ipod.player.YouTubeSignInActivity
import com.ipod.player.data.Album
import com.ipod.player.data.Diag
import com.ipod.player.data.MusicLibrary
import com.ipod.player.data.Song
import com.ipod.player.data.YouTubeAccount
import com.ipod.player.data.YouTubeException
import com.ipod.player.data.YouTubeMusicApi
import com.ipod.player.data.YouTubePlaylist
import com.ipod.player.data.YouTubeStore
import com.ipod.player.data.YouTubeStreamClient
import com.ipod.player.data.YouTubeTrack
import com.ipod.player.player.Player
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

private const val VISIBLE_ROWS = 6

@Composable
fun IpodApp(autoplayVideoId: String? = null) {
    val context = LocalContext.current

    val appearance = remember { AppearanceStore(context) }
    var deviceColor by remember { mutableStateOf(appearance.deviceColor) }
    var screenTheme by remember { mutableStateOf(appearance.screenTheme) }
    var clickSounds by remember { mutableStateOf(appearance.clickSounds) }

    SideEffect {
        IpodColors.apply(deviceColor, screenTheme)
        WheelSound.enabled = clickSounds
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
        Player.play(list, index, shuffle)
        if (nav.last().screen !is Screen.NowPlaying) {
            nav.add(NavEntry(Screen.NowPlaying))
        }
    }

    // YouTube Music playlist import ------------------------------------------------

    val youtubeStore = remember { YouTubeStore(context) }
    val coroutineScope = rememberCoroutineScope()
    var youtubeApiKey by remember { mutableStateOf(youtubeStore.apiKey) }
    var youtubePlaylists by remember { mutableStateOf(youtubeStore.loadPlaylists()) }
    var youtubeDialog by remember { mutableStateOf<YouTubeDialog?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }
    val lastLaunchCrashed = remember { Diag.hasCrash(context) }
    var youtubeBusy by remember { mutableStateOf<String?>(null) }
    var promptImportAfterKey by remember { mutableStateOf(false) }
    var youtubeSearchResults by remember { mutableStateOf<List<YouTubeTrack>>(emptyList()) }
    var accountSignedIn by remember { mutableStateOf(YouTubeAccount.isSignedIn(context)) }
    var accountPlaylists by remember { mutableStateOf<List<YouTubePlaylist>>(emptyList()) }
    var accountTracks by remember {
        mutableStateOf<Map<String, List<YouTubeTrack>>>(emptyMap())
    }

    fun showYouTubeError(error: Exception) {
        youtubeDialog = YouTubeDialog.Error(
            error.message?.takeIf { it.isNotBlank() }
                ?: "Something went wrong talking to YouTube. Try again."
        )
    }

    fun saveYouTubePlaylists(playlists: List<YouTubePlaylist>) {
        youtubePlaylists = playlists.sortedBy { it.title.lowercase() }
        youtubeStore.savePlaylists(youtubePlaylists)
    }

    fun importPlaylist(raw: String) {
        val playlistId = YouTubeMusicApi.parsePlaylistId(raw)
        if (playlistId == null) {
            youtubeDialog = YouTubeDialog.Error(
                "That doesn't look like a playlist link. Copy the playlist link " +
                    "from YouTube Music and try again."
            )
            return
        }
        if (youtubeApiKey.isBlank()) {
            youtubeDialog = YouTubeDialog.ApiKeyRequired
            return
        }

        youtubeDialog = null
        youtubeBusy = "Importing playlist…"
        coroutineScope.launch {
            try {
                val playlist = YouTubeMusicApi.fetchPlaylist(context, playlistId, youtubeApiKey)
                saveYouTubePlaylists(
                    youtubePlaylists.filterNot { it.id == playlist.id } + playlist
                )
                open(Screen.YouTubePlaylistTracks(playlist.id, playlist.title))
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
            youtubeDialog = YouTubeDialog.ApiKeyRequired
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
        youtubeDialog = null
        saveYouTubePlaylists(youtubePlaylists.filterNot { it.id == playlist.id })
        val top = nav.lastOrNull()?.screen
        if (top is Screen.YouTubePlaylistTracks && top.playlistId == playlist.id) {
            goBack()
        }
    }

    fun saveYouTubeApiKey(key: String) {
        val trimmed = key.trim()
        youtubeApiKey = trimmed
        youtubeStore.apiKey = trimmed
        youtubeDialog = if (trimmed.isNotBlank() && promptImportAfterKey) {
            YouTubeDialog.Import
        } else {
            null
        }
        promptImportAfterKey = false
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
        Player.play(songs, startIndex.coerceIn(0, songs.lastIndex), shuffle = false)
        if (nav.last().screen !is Screen.NowPlaying) {
            nav.add(NavEntry(Screen.NowPlaying))
        }
    }

    fun searchYouTube(raw: String) {
        val query = raw.trim()
        if (query.isEmpty()) return
        youtubeDialog = null
        youtubeBusy = "Searching YouTube Music…"
        coroutineScope.launch {
            try {
                val results = YouTubeStreamClient.search(query)
                youtubeSearchResults = results
                if (results.isEmpty()) {
                    youtubeDialog = YouTubeDialog.Error("No songs found for \"$query\".")
                } else {
                    val target = Screen.YouTubeSearchResults(query)
                    if (nav.last().screen is Screen.YouTubeSearchResults) {
                        nav[nav.lastIndex] = NavEntry(target)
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
        val message = error.message.orEmpty()
        return message.contains("session", ignoreCase = true) ||
            message.contains("sign in", ignoreCase = true)
    }

    fun resetAccount() {
        YouTubeAccount.signOut(context)
        accountSignedIn = false
        accountPlaylists = emptyList()
        accountTracks = emptyMap()
    }

    fun fetchAccountPlaylists(openAfterLoad: Boolean) {
        if (!YouTubeAccount.isSignedIn(context)) {
            accountSignedIn = false
            youtubeDialog = YouTubeDialog.Error(
                "Sign in to YouTube Music to see the playlists in your library."
            )
            return
        }
        youtubeBusy = "Loading your playlists…"
        coroutineScope.launch {
            try {
                val loaded = YouTubeAccount.libraryPlaylists(context)
                accountPlaylists = loaded.sortedBy { it.title.lowercase() }
                if (openAfterLoad && nav.last().screen !is Screen.YouTubeAccountPlaylists) {
                    open(Screen.YouTubeAccountPlaylists)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAuthFailure(e)) resetAccount()
                showYouTubeError(e)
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
                val tracks = YouTubeAccount.playlistTracks(context, playlist.id)
                if (tracks.isEmpty()) {
                    youtubeDialog = YouTubeDialog.Error(
                        "\"${playlist.title}\" has no playable tracks."
                    )
                    return@launch
                }
                accountTracks = accountTracks + (playlist.id to tracks)
                open(Screen.YouTubeAccountTracks(playlist.id, playlist.title))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAuthFailure(e)) resetAccount()
                showYouTubeError(e)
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
        youtubeDialog = null
        Player.clearStreamError()
    }

    val youtube = YouTubeActions(
        playlists = youtubePlaylists,
        searchResults = youtubeSearchResults,
        hasApiKey = youtubeApiKey.isNotBlank(),
        signedIn = accountSignedIn,
        accountPlaylists = accountPlaylists,
        onImport = {
            youtubeDialog = if (youtubeApiKey.isBlank()) {
                YouTubeDialog.ApiKeyRequired
            } else {
                YouTubeDialog.Import
            }
        },
        onApiKey = {
            promptImportAfterKey = false
            youtubeDialog = YouTubeDialog.ApiKey
        },
        onSearch = { youtubeDialog = YouTubeDialog.Search },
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
        onDelete = { youtubeDialog = YouTubeDialog.Delete(it) },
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
            accountTracks = emptyMap()
            fetchAccountPlaylists(openAfterLoad = false)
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
            youtubeDialog = YouTubeDialog.StreamError(error.song, error.message)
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
    } else {
        buildRows(
            screen = screen,
            songs = songList,
            albums = albums,
            artists = artists,
            currentSong = currentSong,
            youtube = youtube,
            deviceColor = deviceColor,
            screenTheme = screenTheme,
            clickSounds = clickSounds,
            open = ::open,
            playQueue = { list, index, shuffle -> playQueue(list, index, shuffle) },
            showDiagnostics = { showDiagnostics = true },
            crashOnLastLaunch = lastLaunchCrashed,
            chooseDeviceColor = ::chooseDeviceColor,
            toggleScreenTheme = ::toggleScreenTheme,
            toggleClickSounds = ::toggleClickSounds,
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
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val deviceWidth = min(maxWidth.value, maxHeight.value * 0.60f).dp
                val deviceHeight = deviceWidth / 0.60f

                IpodBody(
                    modifier = Modifier.width(deviceWidth).height(deviceHeight),
                    screenContent = {
                        when (screen) {
                            is Screen.NowPlaying ->
                                IpodNowPlayingScreen(Modifier.fillMaxSize())

                            is Screen.CoverFlow ->
                                IpodCoverFlowScreen(
                                    albums = albums,
                                    selectedIndex = entry.index,
                                    modifier = Modifier.fillMaxSize(),
                                )

                            else -> IpodMenuScreen(
                                title = titleFor(screen),
                                rows = rows,
                                selectedIndex = entry.index,
                                startIndex = entry.start,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    },
                    wheelContent = { wheelSize ->
                        ClickWheel(
                            size = wheelSize,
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

        YouTubeDialogHost(
            dialog = youtubeDialog,
            apiKey = youtubeApiKey,
            busyMessage = youtubeBusy,
            onDismiss = {
                if (youtubeDialog is YouTubeDialog.StreamError) {
                    Player.clearStreamError()
                }
                youtubeDialog = null
            },
            onSaveApiKey = ::saveYouTubeApiKey,
            onImport = ::importPlaylist,
            onDelete = ::removePlaylist,
            onSetApiKey = {
                promptImportAfterKey = true
                youtubeDialog = YouTubeDialog.ApiKey
            },
            onSearch = ::searchYouTube,
            onOpenExternal = ::openYouTubeSongExternally,
        )
    }
}

@Composable
private fun IpodBody(
    modifier: Modifier = Modifier,
    screenContent: @Composable () -> Unit,
    wheelContent: @Composable (androidx.compose.ui.unit.Dp) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxHeight
        val corner = w * 0.09f
        val shape = RoundedCornerShape(corner)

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
                    .padding(horizontal = w * 0.075f, vertical = h * 0.033f)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(h * 0.405f)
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
                    wheelContent(w * 0.795f)
                }
            }
        }
    }
}

private fun buildRows(
    screen: Screen,
    songs: List<Song>,
    albums: List<Album>,
    artists: List<String>,
    currentSong: Song?,
    youtube: YouTubeActions,
    deviceColor: DeviceColor,
    screenTheme: ScreenTheme,
    clickSounds: Boolean,
    open: (Screen) -> Unit,
    playQueue: (List<Song>, Int, Boolean) -> Unit,
    showDiagnostics: () -> Unit,
    crashOnLastLaunch: Boolean,
    chooseDeviceColor: (DeviceColor) -> Unit,
    toggleScreenTheme: () -> Unit,
    toggleClickSounds: () -> Unit,
): List<MenuRow> = when (screen) {
    Screen.Home -> buildList {
        add(MenuRow("Music", chevron = true, onClick = { open(Screen.Music) }))
        add(
            MenuRow(
                title = "YouTube Music",
                subtitle = when {
                    youtube.signedIn -> "Signed in"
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
            add(MenuRow("Now Playing", chevron = true, onClick = { open(Screen.NowPlaying) }))
        }
        add(MenuRow("Settings", chevron = true, onClick = { open(Screen.Settings) }))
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
            MenuRow(song.title, subtitle = song.artist, onClick = { playQueue(songs, i, false) })
        }

    Screen.Albums ->
        if (albums.isEmpty()) listOf(MenuRow("No albums found"))
        else albums.map { album ->
            MenuRow(
                album.title,
                subtitle = album.artist,
                chevron = true,
                onClick = { open(Screen.AlbumSongs(album)) },
            )
        }

    is Screen.AlbumSongs ->
        if (screen.album.songs.isEmpty()) listOf(MenuRow("No songs found"))
        else screen.album.songs.mapIndexed { i, song ->
            MenuRow(song.title, onClick = { playQueue(screen.album.songs, i, false) })
        }

    Screen.Artists ->
        if (artists.isEmpty()) listOf(MenuRow("No artists found"))
        else artists.map { artist ->
            MenuRow(
                artist,
                subtitle = countLabel(songs.count { it.artist == artist }),
                chevron = true,
                onClick = { open(Screen.ArtistSongs(artist)) },
            )
        }

    is Screen.ArtistSongs -> {
        val list = songs.filter { it.artist == screen.artist }
        if (list.isEmpty()) listOf(MenuRow("No songs found"))
        else list.mapIndexed { i, song ->
            MenuRow(song.title, subtitle = song.album, onClick = { playQueue(list, i, false) })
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
                title = "Device Color",
                subtitle = deviceColor.label,
                chevron = true,
                swatch = deviceColor.swatch,
                onClick = { open(Screen.DeviceColors) },
            )
        )
        add(
            MenuRow(
                title = "Screen Theme",
                subtitle = screenTheme.label,
                onClick = toggleScreenTheme,
            )
        )
        add(
            MenuRow(
                title = "Click Wheel Sounds",
                subtitle = if (clickSounds) "On" else "Off",
                onClick = toggleClickSounds,
            )
        )
        add(MenuRow("Songs", subtitle = songs.size.toString()))
        add(MenuRow("Albums", subtitle = albums.size.toString()))
        add(MenuRow("Artists", subtitle = artists.size.toString()))
        add(
            MenuRow(
                title = "YouTube Music",
                subtitle = when {
                    youtube.signedIn -> "Signed in"
                    youtube.playlists.isNotEmpty() -> countLabel(youtube.playlists.size)
                    else -> "Search & stream"
                },
                chevron = true,
                onClick = { open(Screen.YouTube) },
            )
        )
        add(MenuRow("Playback", subtitle = "Background audio"))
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
        add(MenuRow(title = "Version", subtitle = BuildConfig.VERSION_NAME))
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

    Screen.NowPlaying -> emptyList()
}

private fun countLabel(count: Int): String = when (count) {
    0 -> "None"
    1 -> "1 item"
    else -> "$count items"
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
