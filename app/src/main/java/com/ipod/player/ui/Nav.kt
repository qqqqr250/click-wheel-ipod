package com.ipod.player.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.ipod.player.data.Album
import com.ipod.player.data.Song
import com.ipod.player.data.UpdateState
import com.ipod.player.data.YouTubePlaylist
import com.ipod.player.data.YouTubeTrack

sealed interface YouTubeNoticeAction {
    data object None : YouTubeNoticeAction
    data object SetApiKey : YouTubeNoticeAction
    data class OpenSong(val song: Song) : YouTubeNoticeAction
}

sealed interface Screen {
    data object Home : Screen
    data object Music : Screen
    data object Songs : Screen
    data object Albums : Screen
    data object CoverFlow : Screen
    data object Artists : Screen
    data class AlbumSongs(val album: Album) : Screen
    data class ArtistSongs(val artist: String) : Screen
    data object NowPlaying : Screen
    data object Settings : Screen
    data object DeviceColors : Screen
    data object RepeatScreen : Screen
    data object SleepTimerScreen : Screen
    data object WheelSizeScreen : Screen
    data object WheelSensitivityScreen : Screen
    data object ScreenSizeScreen : Screen
    data object CoverFlowStyleScreen : Screen
    data object About : Screen
    data object Update : Screen
    data object YouTube : Screen
    data object YouTubePlaylists : Screen
    data class YouTubePlaylistTracks(val playlistId: String, val title: String) : Screen
    data object YouTubeAccountPlaylists : Screen
    data class YouTubeAccountTracks(val playlistId: String, val title: String) : Screen
    data class YouTubeSearchResults(val query: String) : Screen
    data object YouTubeSearchInput : Screen
    data object YouTubeImportInput : Screen
    data object YouTubeApiKeyInput : Screen
    data class YouTubeRemoveConfirm(val playlist: YouTubePlaylist) : Screen
    data class YouTubeNotice(
        val title: String,
        val message: String,
        val confirmLabel: String = "OK",
        val action: YouTubeNoticeAction = YouTubeNoticeAction.None,
    ) : Screen
}

class YouTubeActions(
    val playlists: List<YouTubePlaylist>,
    val searchResults: List<YouTubeTrack>,
    val hasApiKey: Boolean,
    val signedIn: Boolean,
    val sessionExpired: Boolean,
    val accountPlaylists: List<YouTubePlaylist>,
    val onImport: () -> Unit,
    val onApiKey: () -> Unit,
    val onSearch: () -> Unit,
    val onOpenApp: () -> Unit,
    val onOpenPlaylist: (YouTubePlaylist) -> Unit,
    val onPlayPlaylist: (YouTubePlaylist) -> Unit,
    val onPlayTrack: (YouTubePlaylist, YouTubeTrack) -> Unit,
    val onPlaySearchResult: (Int) -> Unit,
    val onRefresh: (YouTubePlaylist) -> Unit,
    val onDelete: (YouTubePlaylist) -> Unit,
    val onSignIn: () -> Unit,
    val onSignOut: () -> Unit,
    val onOpenAccountPlaylists: () -> Unit,
    val onRefreshAccountPlaylists: () -> Unit,
    val onOpenAccountPlaylist: (YouTubePlaylist) -> Unit,
    val onPlayAccountPlaylist: (YouTubePlaylist) -> Unit,
    val onPlayAccountTrack: (YouTubePlaylist, YouTubeTrack) -> Unit,
    val onOpenAccountExternal: (String) -> Unit,
    val accountTracks: (String) -> List<YouTubeTrack>,
)

class UpdateActions(
    val state: UpdateState,
    val onCheck: () -> Unit,
    val onDownload: () -> Unit,
    val onInstall: () -> Unit,
    val onOpenGitHub: () -> Unit,
)

class NavEntry(val screen: Screen) {
    var index by mutableIntStateOf(0)
    var start by mutableIntStateOf(0)
}

class MenuRow(
    val title: String,
    val subtitle: String? = null,
    val chevron: Boolean = false,
    val check: Boolean = false,
    val swatch: androidx.compose.ui.graphics.Color? = null,
    val art: Song? = null,
    val help: String? = null,
    val onClick: (() -> Unit)? = null,
)

fun titleFor(screen: Screen): String = when (screen) {
    Screen.Home -> "iPod"
    Screen.Music -> "Music"
    Screen.Songs -> "Songs"
    Screen.Albums -> "Albums"
    Screen.CoverFlow -> "Cover Flow"
    Screen.Artists -> "Artists"
    is Screen.AlbumSongs -> screen.album.title
    is Screen.ArtistSongs -> screen.artist
    Screen.NowPlaying -> "Now Playing"
    Screen.Settings -> "Settings"
    Screen.DeviceColors -> "Device Color"
    Screen.RepeatScreen -> "Repeat"
    Screen.SleepTimerScreen -> "Sleep Timer"
    Screen.WheelSizeScreen -> "Click Wheel Size"
    Screen.WheelSensitivityScreen -> "Wheel Sensitivity"
    Screen.ScreenSizeScreen -> "Screen Size"
    Screen.CoverFlowStyleScreen -> "Cover Flow"
    Screen.About -> "About"
    Screen.Update -> "Software Update"
    Screen.YouTube -> "YouTube Music"
    Screen.YouTubePlaylists -> "Playlists"
    is Screen.YouTubePlaylistTracks -> screen.title
    Screen.YouTubeAccountPlaylists -> "Your Playlists"
    is Screen.YouTubeAccountTracks -> screen.title
    is Screen.YouTubeSearchResults -> "Search"
    Screen.YouTubeSearchInput -> "Search"
    Screen.YouTubeImportInput -> "Import Playlist"
    Screen.YouTubeApiKeyInput -> "API Key"
    is Screen.YouTubeRemoveConfirm -> "Remove Playlist"
    is Screen.YouTubeNotice -> screen.title
}
