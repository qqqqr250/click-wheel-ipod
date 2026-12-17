import SwiftUI

extension IpodModel {

    var youtubeHomeSubtitle: String {
        if accountSignedIn { return "Signed in" }
        if accountExpired { return "Sign in again" }
        if !youtubePlaylists.isEmpty { return countLabel(youtubePlaylists.count) }
        return "Search music"
    }

    /// Builds the menu rows for the current screen. Mirrors the Android
    /// `buildRows` function one-for-one so every menu behaves the same.
    func buildRows(for screen: Screen) -> [MenuRow] {
        if !granted {
            return [
                MenuRow(
                    "Allow Music Access",
                    subtitle: permissionAttempts >= 2
                        ? "Open settings to allow access"
                        : "iPod needs your music library",
                    chevron: true,
                    onClick: { self.handlePermissionRow() }
                ),
                MenuRow(
                    "YouTube Music",
                    subtitle: youtubeHomeSubtitle,
                    chevron: true,
                    onClick: { self.open(.youTube) }
                ),
                MenuRow(
                    "Settings",
                    chevron: true,
                    onClick: { self.open(.settings) }
                ),
                MenuRow(
                    "Playback Diagnostics",
                    subtitle: lastLaunchCrashed
                        ? "Last launch crashed — tap to share"
                        : "WebView \(Diag.shared.webViewVersion())",
                    chevron: true,
                    onClick: { self.showDiagnostics = true }
                ),
            ]
        }

        let songs = songList
        let albums = self.albums
        let artists = self.artists

        switch screen {
        case .youTubeSearchInput:
            return [
                MenuRow(
                    "Search",
                    subtitle: searchQuery.trimmed.isEmpty
                        ? "Type a song, artist or album first"
                        : "Stream results in the iPod",
                    onClick: { self.searchYouTube(self.searchQuery) }
                ),
                MenuRow(
                    "Clear",
                    subtitle: searchQuery.isEmpty ? "Nothing typed" : "Erase the text",
                    onClick: { self.searchQuery = "" }
                ),
                MenuRow("Cancel", onClick: { self.goBack() }),
            ]

        case .youTubeImportInput:
            return [
                MenuRow(
                    "Import",
                    subtitle: importLink.trimmed.isEmpty
                        ? "Paste a playlist link first"
                        : "Load the playlist into the iPod",
                    onClick: { self.importPlaylist(self.importLink) }
                ),
                MenuRow(
                    "Clear",
                    subtitle: importLink.isEmpty ? "Nothing pasted" : "Erase the link",
                    onClick: { self.importLink = "" }
                ),
                MenuRow("Cancel", onClick: { self.goBack() }),
            ]

        case .youTubeApiKeyInput:
            return [
                MenuRow(
                    "Save",
                    subtitle: apiKeyDraft.trimmed.isEmpty
                        ? "Paste your API key first"
                        : "Stored only on this device",
                    onClick: { self.saveYouTubeApiKey(self.apiKeyDraft) }
                ),
                MenuRow(
                    "Open Google Cloud Console",
                    subtitle: "Create a free YouTube Data API v3 key",
                    onClick: { YouTubeLinks.openApiConsole() }
                ),
                MenuRow("Cancel", onClick: { self.cancelApiKeyEntry() }),
            ]

        case .youTubeRemoveConfirm(let playlist):
            return [
                MenuRow(
                    "Remove",
                    subtitle: "Only from the iPod — YouTube is unchanged",
                    onClick: { self.removePlaylist(playlist) }
                ),
                MenuRow("Cancel", onClick: { self.goBack() }),
            ]

        case .youTubeNotice(_, _, let confirmLabel, let action):
            var rows = [
                MenuRow(
                    confirmLabel,
                    onClick: { self.handleNoticeConfirm(action) }
                ),
            ]
            if action != .none {
                rows.append(MenuRow("Cancel", onClick: { self.goBack() }))
            }
            return rows

        default:
            break
        }

        switch screen {
        case .home:
            var rows: [MenuRow] = [
                MenuRow("Music", chevron: true, onClick: { self.open(.music) }),
                MenuRow(
                    "YouTube Music",
                    subtitle: youtubeHomeSubtitle,
                    chevron: true,
                    onClick: { self.open(.youTube) }
                ),
            ]
            if !songs.isEmpty {
                rows.append(
                    MenuRow("Shuffle Songs", onClick: { self.playQueue(songs, index: 0, shuffle: true) })
                )
            }
            if let currentSong = currentSong {
                rows.append(
                    MenuRow(
                        "Now Playing",
                        subtitle: currentSong.title,
                        chevron: true,
                        art: currentSong,
                        onClick: { self.open(.nowPlaying) }
                    )
                )
            }
            rows.append(MenuRow("Settings", chevron: true, onClick: { self.open(.settings) }))
            switch updateState {
            case .available, .ready:
                rows.append(
                    MenuRow(
                        "Software Update",
                        subtitle: updateSubtitle(updateState),
                        chevron: true,
                        onClick: { self.open(.update) }
                    )
                )
            default:
                break
            }
            return rows

        case .music:
            return [
                MenuRow(
                    "Cover Flow",
                    subtitle: countLabel(albums.count),
                    chevron: true,
                    onClick: { self.open(.coverFlow) }
                ),
                MenuRow(
                    "Songs",
                    subtitle: countLabel(songs.count),
                    chevron: true,
                    onClick: { self.open(.songs) }
                ),
                MenuRow(
                    "Artists",
                    subtitle: countLabel(artists.count),
                    chevron: true,
                    onClick: { self.open(.artists) }
                ),
                MenuRow(
                    "Albums",
                    subtitle: countLabel(albums.count),
                    chevron: true,
                    onClick: { self.open(.albums) }
                ),
            ]

        case .coverFlow:
            return []

        case .songs:
            if songs.isEmpty { return [MenuRow("No songs found")] }
            return songs.enumerated().map { index, song in
                MenuRow(
                    song.title,
                    subtitle: song.artist,
                    art: song,
                    onClick: { self.playQueue(self.songList, index: index, shuffle: false) }
                )
            }

        case .albums:
            if albums.isEmpty { return [MenuRow("No albums found")] }
            return albums.map { album in
                MenuRow(
                    album.title,
                    subtitle: album.artist,
                    chevron: true,
                    art: album.songs.first,
                    onClick: { self.open(.albumSongs(album)) }
                )
            }

        case .albumSongs(let album):
            if album.songs.isEmpty { return [MenuRow("No songs found")] }
            return album.songs.enumerated().map { index, song in
                MenuRow(
                    song.title,
                    subtitle: song.artist,
                    art: song,
                    onClick: { self.playQueue(album.songs, index: index, shuffle: false) }
                )
            }

        case .artists:
            if artists.isEmpty { return [MenuRow("No artists found")] }
            return artists.map { artist in
                MenuRow(
                    artist,
                    subtitle: countLabel(songs.filter { $0.artist == artist }.count),
                    chevron: true,
                    art: songs.first { $0.artist == artist },
                    onClick: { self.open(.artistSongs(artist)) }
                )
            }

        case .artistSongs(let artist):
            let list = songs.filter { $0.artist == artist }
            if list.isEmpty { return [MenuRow("No songs found")] }
            return list.enumerated().map { index, song in
                MenuRow(
                    song.title,
                    subtitle: song.album,
                    art: song,
                    onClick: { self.playQueue(list, index: index, shuffle: false) }
                )
            }

        case .youTube:
            var rows: [MenuRow] = [
                MenuRow(
                    "Search",
                    subtitle: "Stream in the iPod",
                    chevron: true,
                    onClick: { self.beginInput(.youTubeSearchInput) }
                ),
                MenuRow(
                    "Your Playlists",
                    subtitle: yourPlaylistsSubtitle,
                    chevron: true,
                    onClick: {
                        if self.accountSignedIn {
                            if self.accountPlaylists.isEmpty {
                                self.fetchAccountPlaylists(openAfterLoad: true)
                            } else {
                                self.open(.youTubeAccountPlaylists)
                            }
                        } else {
                            self.beginSignIn()
                        }
                    }
                ),
            ]
            if !youtubePlaylists.isEmpty {
                rows.append(
                    MenuRow(
                        "Imported Playlists",
                        subtitle: countLabel(youtubePlaylists.count),
                        chevron: true,
                        onClick: { self.open(.youTubePlaylists) }
                    )
                )
            }
            return rows

        case .youTubePlaylists:
            if youtubePlaylists.isEmpty { return [MenuRow("No playlists")] }
            return youtubePlaylists.map { playlist in
                let subtitle = playlist.channelTitle.trimmed.isEmpty
                    ? countLabel(playlist.tracks.count)
                    : "\(playlist.channelTitle) · \(countLabel(playlist.tracks.count))"
                return MenuRow(
                    playlist.title,
                    subtitle: subtitle,
                    chevron: true,
                    onClick: { self.openPlaylistInYouTube(playlist) }
                )
            }

        case .youTubePlaylistTracks(let playlistId, _):
            guard let playlist = youtubePlaylists.first(where: { $0.id == playlistId }) else {
                return [MenuRow("Playlist not found", subtitle: "It may have been removed")]
            }
            var rows: [MenuRow] = [
                MenuRow(
                    "Play All",
                    subtitle: "Stream in the iPod",
                    onClick: { self.playYouTubeTracks(playlist.tracks, startIndex: 0, playlistId: playlist.id) }
                ),
                MenuRow(
                    "Refresh",
                    subtitle: "Update from YouTube",
                    onClick: { self.refreshPlaylist(playlist) }
                ),
                MenuRow(
                    "Remove",
                    onClick: { self.open(.youTubeRemoveConfirm(playlist)) }
                ),
                MenuRow(
                    "Open in YouTube Music",
                    subtitle: "Play in the official app",
                    onClick: { self.openPlaylistInYouTube(playlist) }
                ),
            ]
            if playlist.tracks.isEmpty {
                rows.append(MenuRow("No tracks available"))
            } else {
                for track in playlist.tracks {
                    rows.append(
                        MenuRow(
                            track.title,
                            subtitle: track.artist,
                            onClick: {
                                let index = playlist.tracks.firstIndex { $0.videoId == track.videoId } ?? 0
                                self.playYouTubeTracks(playlist.tracks, startIndex: index, playlistId: playlist.id)
                            }
                        )
                    )
                }
            }
            return rows

        case .youTubeAccountPlaylists:
            var rows: [MenuRow] = []
            if !accountSignedIn {
                rows.append(
                    MenuRow(
                        "Sign In",
                        subtitle: accountExpired
                            ? "Session expired — sign in again"
                            : "Sign in to YouTube Music",
                        chevron: true,
                        onClick: { self.beginSignIn() }
                    )
                )
            }
            rows.append(
                MenuRow(
                    "Refresh",
                    subtitle: "Reload from YouTube Music",
                    onClick: { self.fetchAccountPlaylists(openAfterLoad: false, clearTracks: true) }
                )
            )
            rows.append(
                MenuRow(
                    "Sign Out",
                    subtitle: "Remove the saved Google session",
                    onClick: { self.signOutAccount() }
                )
            )
            if accountPlaylists.isEmpty {
                rows.append(MenuRow("No playlists", subtitle: "Create playlists in YouTube Music"))
            } else {
                for playlist in accountPlaylists {
                    rows.append(
                        MenuRow(
                            playlist.title,
                            subtitle: playlist.channelTitle.trimmed.isEmpty ? "Playlist" : playlist.channelTitle,
                            chevron: true,
                            onClick: { self.openAccountPlaylist(playlist) }
                        )
                    )
                }
            }
            return rows

        case .youTubeAccountTracks(let playlistId, _):
            let playlist = accountPlaylists.first { $0.id == playlistId }
            let tracks = accountTracks[playlistId] ?? []
            var rows: [MenuRow] = [
                MenuRow(
                    "Play All",
                    subtitle: "Stream in the iPod",
                    onClick: {
                        let list = self.accountTracks[playlistId] ?? []
                        self.playYouTubeTracks(list, startIndex: 0, playlistId: playlistId)
                    }
                ),
                MenuRow(
                    "Open in YouTube Music",
                    subtitle: "Play in the official app",
                    onClick: {
                        if self.player.isPlaying { self.player.pause() }
                        YouTubeLinks.openPlaylist(playlistId)
                    }
                ),
            ]
            if tracks.isEmpty {
                rows.append(MenuRow("Loading…"))
            } else {
                for track in tracks {
                    rows.append(
                        MenuRow(
                            track.title,
                            subtitle: track.artist,
                            onClick: {
                                let list = self.accountTracks[playlistId] ?? []
                                let index = list.firstIndex { $0.videoId == track.videoId } ?? 0
                                self.playYouTubeTracks(list, startIndex: index, playlistId: playlistId)
                            }
                        )
                    )
                }
            }
            _ = playlist
            return rows

        case .youTubeSearchResults:
            var rows: [MenuRow] = [
                MenuRow(
                    "Search Again",
                    subtitle: "New search",
                    chevron: true,
                    onClick: { self.beginInput(.youTubeSearchInput) }
                ),
            ]
            if youtubeSearchResults.isEmpty {
                rows.append(MenuRow("No songs found"))
            } else {
                for (index, track) in youtubeSearchResults.enumerated() {
                    rows.append(
                        MenuRow(
                            track.title,
                            subtitle: track.artist,
                            onClick: {
                                self.playYouTubeTracks(
                                    self.youtubeSearchResults,
                                    startIndex: index,
                                    playlistId: nil
                                )
                            }
                        )
                    )
                }
            }
            return rows

        case .settings:
            return settingsRows(songs: songs, albums: albums, artists: artists)

        case .deviceColors:
            return DeviceColor.allCases.map { color in
                MenuRow(
                    color.label,
                    subtitle: color == deviceColor ? "Selected" : nil,
                    check: color == deviceColor,
                    swatch: color.swatch,
                    onClick: { self.chooseDeviceColor(color) }
                )
            }

        case .repeatScreen:
            return RepeatMode.allCases.map { mode in
                MenuRow(
                    mode.label,
                    subtitle: mode == repeatMode ? "Selected" : nil,
                    check: mode == repeatMode,
                    help: {
                        switch mode {
                        case .off: return "Stop at the end of the queue."
                        case .all: return "Start the queue again after the last song."
                        case .one: return "Play the current song over and over."
                        }
                    }(),
                    onClick: { self.chooseRepeat(mode) }
                )
            }

        case .sleepTimerScreen:
            return SleepTimerOption.allCases.map { option in
                MenuRow(
                    option.label,
                    subtitle: option == player.sleepTimer ? "Selected" : nil,
                    check: option == player.sleepTimer,
                    help: {
                        switch option {
                        case .off: return "No sleep timer. Playback continues normally."
                        case .endOfTrack: return "Pause when the current song finishes."
                        default: return "Pause playback automatically after \(option.label)."
                        }
                    }(),
                    onClick: { self.chooseSleepTimer(option) }
                )
            }

        case .screenSizeScreen:
            return ScreenSize.allCases.map { size in
                MenuRow(
                    size.label,
                    subtitle: size == screenSize ? "Selected" : nil,
                    check: size == screenSize,
                    help: {
                        switch size {
                        case .small: return "A compact screen with smaller text and more room for the wheel."
                        case .medium: return "The standard iPod screen."
                        case .large: return "A bigger screen with larger, easier-to-read text."
                        }
                    }(),
                    onClick: { self.chooseScreenSize(size) }
                )
            }

        case .wheelSizeScreen:
            return WheelSize.allCases.map { size in
                MenuRow(
                    size.label,
                    subtitle: size == wheelSize ? "Selected" : nil,
                    check: size == wheelSize,
                    help: {
                        switch size {
                        case .small: return "A compact wheel with more body around it."
                        case .medium: return "The standard iPod wheel."
                        case .large: return "A larger wheel that is easier to reach."
                        }
                    }(),
                    onClick: { self.chooseWheelSize(size) }
                )
            }

        case .wheelSensitivityScreen:
            return WheelSensitivity.allCases.map { level in
                MenuRow(
                    level.label,
                    subtitle: level == wheelSensitivity ? "Selected" : nil,
                    check: level == wheelSensitivity,
                    help: {
                        switch level {
                        case .low: return "Needs a longer turn for each row."
                        case .medium: return "The standard iPod feel."
                        case .high: return "A short turn moves quickly through lists."
                        }
                    }(),
                    onClick: { self.chooseWheelSensitivity(level) }
                )
            }

        case .coverFlowStyleScreen:
            return CoverFlowStyle.allCases.map { style in
                MenuRow(
                    style.label,
                    subtitle: style == coverFlowStyle ? "Selected" : nil,
                    check: style == coverFlowStyle,
                    help: {
                        switch style {
                        case .original: return "The classic row of angled covers."
                        case .big: return "A larger cover with fewer neighbours."
                        }
                    }(),
                    onClick: { self.chooseCoverFlowStyle(style) }
                )
            }

        case .about:
            return [
                MenuRow("iPod for iOS", subtitle: "Version \(AppInfo.version)"),
                MenuRow(
                    "Source Code",
                    subtitle: "github.com/qqqqr250/click-wheel-ipod",
                    chevron: true,
                    onClick: { YouTubeLinks.openRepo() }
                ),
                MenuRow(
                    "License",
                    subtitle: "MIT",
                    chevron: true,
                    onClick: { YouTubeLinks.openLicense() }
                ),
                MenuRow("Built with", subtitle: "Swift and SwiftUI"),
                MenuRow("Music", subtitle: "Device library and YouTube Music"),
                MenuRow("Disclaimer", subtitle: "Not affiliated with Apple"),
            ]

        case .update:
            return updateRows()

        case .nowPlaying:
            return []

        default:
            return []
        }
    }

    private var yourPlaylistsSubtitle: String {
        if !accountSignedIn && accountExpired { return "Sign in again" }
        if !accountSignedIn { return "Sign in to your Google account" }
        if !accountPlaylists.isEmpty { return countLabel(accountPlaylists.count) }
        return "From YouTube Music"
    }

    private func settingsRows(songs: [Song], albums: [Album], artists: [String]) -> [MenuRow] {
        let sleepSubtitle: String
        switch player.sleepTimer {
        case .off:
            sleepSubtitle = "Off"
        case .endOfTrack:
            sleepSubtitle = "End of track"
        default:
            sleepSubtitle = "\(player.sleepTimer.label) · \(sleepCountdown(player.sleepRemainingMs))"
        }

        return [
            MenuRow(
                "Shuffle",
                subtitle: shuffleEnabled ? "Songs" : "Off",
                check: shuffleEnabled,
                help: "Shuffles the queue whenever you start music. Shuffle Songs on the main menu always shuffles.",
                onClick: { self.toggleShuffle() }
            ),
            MenuRow(
                "Repeat",
                subtitle: repeatMode.label,
                chevron: true,
                help: "Repeat All keeps the queue going after the last track. Repeat One plays the current song again.",
                onClick: { self.open(.repeatScreen) }
            ),
            MenuRow(
                "Sleep Timer",
                subtitle: sleepSubtitle,
                chevron: true,
                help: "Stops playback after a set time, or when the current song ends. The countdown keeps running in the background.",
                onClick: { self.open(.sleepTimerScreen) }
            ),
            MenuRow(
                "Cover Flow",
                subtitle: coverFlowStyle.label,
                chevron: true,
                help: "Original shows the classic angled row. Big fills more of the screen with the current cover.",
                onClick: { self.open(.coverFlowStyleScreen) }
            ),
            MenuRow(
                "Device Color",
                subtitle: deviceColor.label,
                chevron: true,
                swatch: deviceColor.swatch,
                help: "Changes the colour of the iPod body. The wheel and trim follow the same finish.",
                onClick: { self.open(.deviceColors) }
            ),
            MenuRow(
                "Screen Theme",
                subtitle: screenTheme.label,
                help: "Switches the screen between the classic light look and a dim dark theme.",
                onClick: { self.toggleScreenTheme() }
            ),
            MenuRow(
                "Screen Size",
                subtitle: screenSize.label,
                chevron: true,
                help: "Makes the iPod's screen and the menus inside it smaller or larger. Large is easier to read; Small fits more rows and gives the wheel more room.",
                onClick: { self.open(.screenSizeScreen) }
            ),
            MenuRow(
                "Click Wheel Size",
                subtitle: wheelSize.label,
                chevron: true,
                help: "Makes the wheel smaller or larger. Large is easier to reach; Small leaves more room around the body.",
                onClick: { self.open(.wheelSizeScreen) }
            ),
            MenuRow(
                "Wheel Sensitivity",
                subtitle: wheelSensitivity.label,
                chevron: true,
                help: "How far the wheel must turn to move one row. High scrolls faster with a shorter turn.",
                onClick: { self.open(.wheelSensitivityScreen) }
            ),
            MenuRow(
                "Click Wheel Sounds",
                subtitle: clickSounds ? "On" : "Off",
                help: "Plays the little mechanical tick as you turn the wheel and press its buttons.",
                onClick: { self.toggleClickSounds() }
            ),
            MenuRow(
                "Vibrate",
                subtitle: hapticsEnabled ? "On" : "Off",
                help: "Gives a short vibration as you scroll and press the wheel.",
                onClick: { self.toggleHaptics() }
            ),
            MenuRow(
                "Split Screen",
                subtitle: splitScreen ? "On" : "Off",
                help: "Shows artwork, or a description of the highlighted setting, in a panel beside the menu.",
                onClick: { self.toggleSplitScreen() }
            ),
            MenuRow(
                "Immersive Mode",
                subtitle: immersive ? "On" : "Off",
                help: "Hides the system status bar and home indicator so the iPod fills the screen.",
                onClick: { self.toggleImmersive() }
            ),
            MenuRow(
                "Full Screen",
                subtitle: fullScreen ? "On" : "Off",
                help: "Stretches the iPod body to the edges of the display. Turn it off to keep the classic proportions with a backdrop around the body.",
                onClick: { self.toggleFullScreen() }
            ),
            MenuRow(
                "Show Tutorial",
                chevron: true,
                help: "A short guide to the wheel, menus and Now Playing screen.",
                onClick: { self.showTutorial = true }
            ),
            MenuRow("Songs", subtitle: "\(songs.count)"),
            MenuRow("Albums", subtitle: "\(albums.count)"),
            MenuRow("Artists", subtitle: "\(artists.count)"),
            MenuRow(
                "Playback Diagnostics",
                subtitle: lastLaunchCrashed
                    ? "Last launch crashed — tap to share"
                    : "WebView \(Diag.shared.webViewVersion())",
                chevron: true,
                onClick: { self.showDiagnostics = true }
            ),
            MenuRow(
                "Software Update",
                subtitle: updateSubtitle(updateState),
                chevron: true,
                help: "Checks GitHub for a newer iOS build. iOS doesn't let an app install its own update, so the release page opens on GitHub. Settings and sign-in are kept.",
                onClick: { self.open(.update) }
            ),
            MenuRow(
                "About",
                subtitle: "Version \(AppInfo.version)",
                chevron: true,
                onClick: { self.open(.about) }
            ),
            MenuRow(
                "Reset Settings",
                chevron: true,
                onClick: { self.showResetDialog = true }
            ),
        ]
    }

    private func updateRows() -> [MenuRow] {
        var rows: [MenuRow] = [
            MenuRow("Installed Version", subtitle: AppInfo.version),
        ]
        switch updateState {
        case .idle:
            rows.append(
                MenuRow(
                    "Check for Updates",
                    subtitle: "Look for a newer version",
                    chevron: true,
                    onClick: { self.checkForUpdate(announce: true) }
                )
            )
        case .checking:
            rows.append(MenuRow("Checking for Updates…", subtitle: "Talking to GitHub"))
        case .upToDate:
            rows.append(
                MenuRow(
                    "Up to Date",
                    subtitle: "Version \(AppInfo.version) is the latest"
                )
            )
            rows.append(
                MenuRow(
                    "Check Again",
                    subtitle: "Look for a newer version",
                    chevron: true,
                    onClick: { self.checkForUpdate(announce: true) }
                )
            )
        case .available(let release), .ready(let release):
            let size = formatUpdateSize(release.sizeBytes)
            rows.append(
                MenuRow(
                    "Get Version \(release.version)",
                    subtitle: size.isEmpty
                        ? "Open the release page on GitHub"
                        : "\(size) · Open the release page on GitHub",
                    chevron: true,
                    onClick: { self.openUpdatePage() }
                )
            )
            rows.append(
                MenuRow(
                    "Check Again",
                    subtitle: "Look for a newer version",
                    chevron: true,
                    onClick: { self.checkForUpdate(announce: true) }
                )
            )
        case .failed:
            rows.append(
                MenuRow(
                    "Check Again",
                    subtitle: "Last check failed — tap to retry",
                    chevron: true,
                    onClick: { self.checkForUpdate(announce: true) }
                )
            )
        }
        rows.append(
            MenuRow(
                "Open on GitHub",
                subtitle: "Releases page",
                chevron: true,
                onClick: { self.openUpdatePage() }
            )
        )
        rows.append(
            MenuRow(
                "Your Data",
                subtitle: "Settings and sign-in are kept",
                help: "iOS doesn't allow an app to install its own update. Install the new build from GitHub or TestFlight over this app and your settings, playlists and YouTube Music sign-in stay on this device."
            )
        )
        return rows
    }
}
