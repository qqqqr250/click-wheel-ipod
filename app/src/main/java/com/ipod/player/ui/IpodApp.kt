package com.ipod.player.ui

import android.Manifest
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ipod.player.data.Album
import com.ipod.player.data.MusicLibrary
import com.ipod.player.data.Song
import com.ipod.player.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

private const val VISIBLE_ROWS = 6

@Composable
fun IpodApp() {
    val context = LocalContext.current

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

    fun playQueue(list: List<Song>, index: Int, shuffle: Boolean = false) {
        if (list.isEmpty()) return
        Player.play(list, index, shuffle)
        if (nav.last().screen !is Screen.NowPlaying) {
            nav.add(NavEntry(Screen.NowPlaying))
        }
    }

    val currentSong = Player.current

    val rows: List<MenuRow> = if (!granted) {
        listOf(
            MenuRow(
                title = "Allow Music Access",
                subtitle = if (permissionAttempts >= 2) {
                    "Open settings to allow access"
                } else {
                    "iPod needs your music library"
                },
                chevron = true,
                onClick = {
                    if (permissionAttempts >= 2) openAppSettings(context) else requestPermissions()
                },
            )
        )
    } else {
        buildRows(
            screen = screen,
            songs = songList,
            albums = albums,
            artists = artists,
            currentSong = currentSong,
            open = ::open,
            playQueue = { list, index, shuffle -> playQueue(list, index, shuffle) },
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
        if (screen !is Screen.NowPlaying && rows.isNotEmpty()) {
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

    val onSelect: () -> Unit = { rows.getOrNull(entry.index)?.onClick?.invoke() }

    val goBack: () -> Unit = {
        if (nav.size > 1) nav.removeAt(nav.lastIndex)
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
                        if (screen is Screen.NowPlaying) {
                            IpodNowPlayingScreen(Modifier.fillMaxSize())
                        } else {
                            IpodMenuScreen(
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
    open: (Screen) -> Unit,
    playQueue: (List<Song>, Int, Boolean) -> Unit,
): List<MenuRow> = when (screen) {
    Screen.Home -> buildList {
        add(MenuRow("Music", chevron = true, onClick = { open(Screen.Music) }))
        if (songs.isNotEmpty()) {
            add(MenuRow("Shuffle Songs", onClick = { playQueue(songs, 0, true) }))
        }
        if (currentSong != null) {
            add(MenuRow("Now Playing", chevron = true, onClick = { open(Screen.NowPlaying) }))
        }
        add(MenuRow("Settings", chevron = true, onClick = { open(Screen.Settings) }))
    }

    Screen.Music -> listOf(
        MenuRow("Songs", subtitle = countLabel(songs.size), chevron = true, onClick = { open(Screen.Songs) }),
        MenuRow("Artists", subtitle = countLabel(artists.size), chevron = true, onClick = { open(Screen.Artists) }),
        MenuRow("Albums", subtitle = countLabel(albums.size), chevron = true, onClick = { open(Screen.Albums) }),
    )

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

    Screen.Settings -> listOf(
        MenuRow("Songs", subtitle = songs.size.toString()),
        MenuRow("Albums", subtitle = albums.size.toString()),
        MenuRow("Artists", subtitle = artists.size.toString()),
        MenuRow("Playback", subtitle = "Background audio"),
        MenuRow("Version", subtitle = "1.0"),
    )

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
