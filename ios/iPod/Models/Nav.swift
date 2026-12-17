import SwiftUI

enum Screen: Equatable {
    case home
    case music
    case songs
    case albums
    case coverFlow
    case artists
    case albumSongs(Album)
    case artistSongs(String)
    case nowPlaying
    case settings
    case deviceColors
    case repeatScreen
    case sleepTimerScreen
    case wheelSizeScreen
    case wheelSensitivityScreen
    case screenSizeScreen
    case coverFlowStyleScreen
    case about
    case update
    case youTube
    case youTubePlaylists
    case youTubePlaylistTracks(playlistId: String, title: String)
    case youTubeAccountPlaylists
    case youTubeAccountTracks(playlistId: String, title: String)
    case youTubeSearchResults(query: String)
    case youTubeSearchInput
    case youTubeImportInput
    case youTubeApiKeyInput
    case youTubeRemoveConfirm(YouTubePlaylist)
    case youTubeNotice(title: String, message: String, confirmLabel: String, action: YouTubeNoticeAction)
}

struct NavEntry {
    var screen: Screen
    var index: Int = 0
    var start: Int = 0
}

struct MenuRow: Identifiable {
    let id = UUID()
    let title: String
    var subtitle: String? = nil
    var chevron: Bool = false
    var check: Bool = false
    var swatch: Color? = nil
    var art: Song? = nil
    var help: String? = nil
    var onClick: (() -> Void)? = nil

    init(
        _ title: String,
        subtitle: String? = nil,
        chevron: Bool = false,
        check: Bool = false,
        swatch: Color? = nil,
        art: Song? = nil,
        help: String? = nil,
        onClick: (() -> Void)? = nil
    ) {
        self.title = title
        self.subtitle = subtitle
        self.chevron = chevron
        self.check = check
        self.swatch = swatch
        self.art = art
        self.help = help
        self.onClick = onClick
    }
}

func titleFor(_ screen: Screen) -> String {
    switch screen {
    case .home: return "iPod"
    case .music: return "Music"
    case .songs: return "Songs"
    case .albums: return "Albums"
    case .coverFlow: return "Cover Flow"
    case .artists: return "Artists"
    case .albumSongs(let album): return album.title
    case .artistSongs(let artist): return artist
    case .nowPlaying: return "Now Playing"
    case .settings: return "Settings"
    case .deviceColors: return "Device Color"
    case .repeatScreen: return "Repeat"
    case .sleepTimerScreen: return "Sleep Timer"
    case .wheelSizeScreen: return "Click Wheel Size"
    case .wheelSensitivityScreen: return "Wheel Sensitivity"
    case .screenSizeScreen: return "Screen Size"
    case .coverFlowStyleScreen: return "Cover Flow"
    case .about: return "About"
    case .update: return "Software Update"
    case .youTube: return "YouTube Music"
    case .youTubePlaylists: return "Playlists"
    case .youTubePlaylistTracks(_, let title): return title
    case .youTubeAccountPlaylists: return "Your Playlists"
    case .youTubeAccountTracks(_, let title): return title
    case .youTubeSearchResults: return "Search"
    case .youTubeSearchInput: return "Search"
    case .youTubeImportInput: return "Import Playlist"
    case .youTubeApiKeyInput: return "API Key"
    case .youTubeRemoveConfirm: return "Remove Playlist"
    case .youTubeNotice(let title, _, _, _): return title
    }
}
