package com.ipod.player.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.ipod.player.data.Album
import com.ipod.player.data.Song

sealed interface Screen {
    data object Home : Screen
    data object Music : Screen
    data object Songs : Screen
    data object Albums : Screen
    data object Artists : Screen
    data class AlbumSongs(val album: Album) : Screen
    data class ArtistSongs(val artist: String) : Screen
    data object NowPlaying : Screen
    data object Settings : Screen
}

class NavEntry(val screen: Screen) {
    var index by mutableIntStateOf(0)
    var start by mutableIntStateOf(0)
}

class MenuRow(
    val title: String,
    val subtitle: String? = null,
    val chevron: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

fun titleFor(screen: Screen): String = when (screen) {
    Screen.Home -> "iPod"
    Screen.Music -> "Music"
    Screen.Songs -> "Songs"
    Screen.Albums -> "Albums"
    Screen.Artists -> "Artists"
    is Screen.AlbumSongs -> screen.album.title
    is Screen.ArtistSongs -> screen.artist
    Screen.NowPlaying -> "Now Playing"
    Screen.Settings -> "Settings"
}
