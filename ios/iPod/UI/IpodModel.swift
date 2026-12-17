import Combine
import Foundation
import MediaPlayer
import SwiftUI
import UIKit

/// All app state and behaviour: appearance settings, local library access,
/// navigation, YouTube Music actions and update checks. The views are a thin
/// rendering layer over this single observable model.
@MainActor
final class IpodModel: ObservableObject {

    private enum Keys {
        static let device = "device_color"
        static let screen = "screen_theme"
        static let click = "click_sounds"
        static let shuffle = "shuffle"
        static let repeatMode = "repeat"
        static let haptics = "haptics"
        static let wheelSize = "wheel_size"
        static let wheelSensitivity = "wheel_sensitivity"
        static let screenSize = "screen_size"
        static let splitScreen = "split_screen"
        static let coverFlow = "cover_flow"
        static let immersive = "immersive"
        static let fullScreen = "full_screen"
        static let tutorialSeen = "tutorial_seen"
    }

    let player: Player
    private let defaults = UserDefaults.standard
    private let youtubeStore = YouTubeStore()
    private var cancellables = Set<AnyCancellable>()
    private var launched = false
    private var promptImportAfterKey = false

    // MARK: Appearance

    @Published var deviceColor: DeviceColor
    @Published var screenTheme: ScreenTheme
    @Published var clickSounds: Bool
    @Published var shuffleEnabled: Bool
    @Published var repeatMode: RepeatMode
    @Published var hapticsEnabled: Bool
    @Published var wheelSize: WheelSize
    @Published var wheelSensitivity: WheelSensitivity
    @Published var screenSize: ScreenSize
    @Published var splitScreen: Bool
    @Published var coverFlowStyle: CoverFlowStyle
    @Published var immersive: Bool
    @Published var fullScreen: Bool

    // MARK: Local library

    @Published var granted = false
    @Published var permissionAttempts = 0
    @Published var songs: [Song]? = nil

    // MARK: Navigation and UI

    @Published var nav: [NavEntry] = [NavEntry(screen: .home)]
    @Published var keyboardVisible = true
    @Published var keyboardShift = false
    @Published var keyboardSymbols = false
    @Published var showTutorial = false
    @Published var showResetDialog = false
    @Published var showDiagnostics = false
    @Published var showSignIn = false
    @Published var toast: String? = nil
    @Published private(set) var lastLaunchCrashed = false

    // MARK: YouTube Music

    @Published var youtubeApiKey = ""
    @Published var youtubePlaylists: [YouTubePlaylist] = []
    @Published var searchQuery = ""
    @Published var importLink = ""
    @Published var apiKeyDraft = ""
    @Published var youtubeSearchResults: [YouTubeTrack] = []
    @Published var accountSignedIn = false
    @Published var accountExpired = false
    @Published var accountPlaylists: [YouTubePlaylist] = []
    @Published var accountTracks: [String: [YouTubeTrack]] = [:]
    @Published var youtubeBusy: String? = nil

    // MARK: Updates

    @Published var updateState: UpdateState = .idle

    // MARK: Init

    init() {
        let d = UserDefaults.standard
        deviceColor = DeviceColor(rawValue: d.string(forKey: Keys.device) ?? "") ?? .silver
        screenTheme = ScreenTheme(rawValue: d.string(forKey: Keys.screen) ?? "") ?? .light
        clickSounds = d.object(forKey: Keys.click) == nil ? true : d.bool(forKey: Keys.click)
        shuffleEnabled = d.bool(forKey: Keys.shuffle)
        repeatMode = RepeatMode(rawValue: d.string(forKey: Keys.repeatMode) ?? "") ?? .off
        hapticsEnabled = d.object(forKey: Keys.haptics) == nil ? true : d.bool(forKey: Keys.haptics)
        wheelSize = WheelSize(rawValue: d.string(forKey: Keys.wheelSize) ?? "") ?? .medium
        wheelSensitivity = WheelSensitivity(rawValue: d.string(forKey: Keys.wheelSensitivity) ?? "") ?? .medium
        screenSize = ScreenSize(rawValue: d.string(forKey: Keys.screenSize) ?? "") ?? .medium
        splitScreen = d.object(forKey: Keys.splitScreen) == nil ? true : d.bool(forKey: Keys.splitScreen)
        coverFlowStyle = CoverFlowStyle(rawValue: d.string(forKey: Keys.coverFlow) ?? "") ?? .original
        immersive = d.bool(forKey: Keys.immersive)
        fullScreen = d.object(forKey: Keys.fullScreen) == nil ? true : d.bool(forKey: Keys.fullScreen)
        showTutorial = !d.bool(forKey: Keys.tutorialSeen)

        player = Player.shared
        youtubeApiKey = youtubeStore.apiKey
        youtubePlaylists = youtubeStore.loadPlaylists()
        accountSignedIn = YouTubeCookies.isSignedIn()
        accountExpired = YouTubeCookies.isExpired()

        applyRuntimeSettings()
        installSubscriptions()
    }

    private func applyRuntimeSettings() {
        WheelSound.shared.enabled = clickSounds
        WheelHaptics.enabled = hapticsEnabled
        player.repeatMode = repeatMode
    }

    private func installSubscriptions() {
        // Forward playback changes so every menu subtitle updates live.
        player.objectWillChange
            .sink { [weak self] _ in
                self?.objectWillChange.send()
            }
            .store(in: &cancellables)

        player.$streamError
            .receive(on: DispatchQueue.main)
            .sink { [weak self] error in
                guard let self = self, let error = error else { return }
                self.player.clearStreamError()
                self.showNotice(
                    title: "Can't Play This Track",
                    message: error.message,
                    confirmLabel: "Open in YouTube Music",
                    action: .openSong(error.song)
                )
            }
            .store(in: &cancellables)

        player.streamResolver = { song, forceDirect in
            guard let videoId = song.videoId, !videoId.isEmpty else {
                throw YouTubeError("This track has no YouTube id.")
            }
            return try await YouTubeSourceResolver.shared.resolve(
                videoId: videoId,
                forceDirect: forceDirect
            )
        }
    }

    // MARK: Computed

    var palette: IpodColors {
        IpodColors(deviceColor: deviceColor, theme: screenTheme)
    }

    var songList: [Song] { songs ?? [] }
    var albums: [Album] { MusicLibrary.albums(from: songList) }
    var artists: [String] { MusicLibrary.artists(from: songList) }
    var entry: NavEntry { nav.last ?? NavEntry(screen: .home) }
    var screen: Screen { entry.screen }
    var currentSong: Song? { player.current }

    // MARK: Launch

    func onLaunch() {
        guard !launched else { return }
        launched = true
        Diag.shared.markLaunchStarted()
        lastLaunchCrashed = Diag.shared.crashedOnLastLaunch
        Diag.shared.i("iPod", "launch \(AppInfo.version) on iOS \(UIDevice.current.systemVersion)")

        refreshLibraryAccess()
        if MPMediaLibrary.authorizationStatus() == .notDetermined {
            requestLibraryAccess()
        }

        Task { @MainActor in
            await YouTubeCookies.syncSessionOnStartup()
            self.accountSignedIn = YouTubeCookies.isSignedIn()
            self.accountExpired = YouTubeCookies.isExpired()
        }

        checkForUpdate(announce: false)
    }

    // MARK: Appearance actions

    func chooseDeviceColor(_ color: DeviceColor) {
        deviceColor = color
        defaults.set(color.rawValue, forKey: Keys.device)
    }

    func toggleScreenTheme() {
        screenTheme = screenTheme == .light ? .dark : .light
        defaults.set(screenTheme.rawValue, forKey: Keys.screen)
    }

    func toggleClickSounds() {
        clickSounds.toggle()
        WheelSound.shared.enabled = clickSounds
        defaults.set(clickSounds, forKey: Keys.click)
    }

    func toggleShuffle() {
        shuffleEnabled.toggle()
        defaults.set(shuffleEnabled, forKey: Keys.shuffle)
    }

    func chooseRepeat(_ mode: RepeatMode) {
        repeatMode = mode
        player.repeatMode = mode
        defaults.set(mode.rawValue, forKey: Keys.repeatMode)
    }

    func chooseSleepTimer(_ option: SleepTimerOption) {
        player.setSleepTimer(option)
    }

    func toggleHaptics() {
        hapticsEnabled.toggle()
        WheelHaptics.enabled = hapticsEnabled
        defaults.set(hapticsEnabled, forKey: Keys.haptics)
    }

    func chooseWheelSize(_ size: WheelSize) {
        wheelSize = size
        defaults.set(size.rawValue, forKey: Keys.wheelSize)
    }

    func chooseWheelSensitivity(_ sensitivity: WheelSensitivity) {
        wheelSensitivity = sensitivity
        defaults.set(sensitivity.rawValue, forKey: Keys.wheelSensitivity)
    }

    func chooseScreenSize(_ size: ScreenSize) {
        screenSize = size
        defaults.set(size.rawValue, forKey: Keys.screenSize)
    }

    func toggleSplitScreen() {
        splitScreen.toggle()
        defaults.set(splitScreen, forKey: Keys.splitScreen)
    }

    func chooseCoverFlowStyle(_ style: CoverFlowStyle) {
        coverFlowStyle = style
        defaults.set(style.rawValue, forKey: Keys.coverFlow)
    }

    func toggleImmersive() {
        immersive.toggle()
        defaults.set(immersive, forKey: Keys.immersive)
    }

    func toggleFullScreen() {
        fullScreen.toggle()
        defaults.set(fullScreen, forKey: Keys.fullScreen)
    }

    func finishTutorial() {
        showTutorial = false
        defaults.set(true, forKey: Keys.tutorialSeen)
    }

    func resetSettings() {
        for key in [
            Keys.device, Keys.screen, Keys.click, Keys.shuffle, Keys.repeatMode,
            Keys.haptics, Keys.wheelSize, Keys.wheelSensitivity, Keys.screenSize,
            Keys.splitScreen, Keys.coverFlow, Keys.immersive, Keys.fullScreen,
            Keys.tutorialSeen,
        ] {
            defaults.removeObject(forKey: key)
        }
        deviceColor = .silver
        screenTheme = .light
        clickSounds = true
        shuffleEnabled = false
        repeatMode = .off
        hapticsEnabled = true
        wheelSize = .medium
        wheelSensitivity = .medium
        screenSize = .medium
        splitScreen = true
        coverFlowStyle = .original
        immersive = false
        fullScreen = true
        showResetDialog = false
        showTutorial = false
        applyRuntimeSettings()
        player.setSleepTimer(.off)
        showToast("Settings reset")
    }

    func showToast(_ message: String) {
        toast = message
        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 1_600_000_000)
            if self?.toast == message {
                self?.toast = nil
            }
        }
    }

    // MARK: Local library access

    func refreshLibraryAccess() {
        let status = MPMediaLibrary.authorizationStatus()
        granted = status == .authorized
        if granted && songs == nil {
            loadLibrary()
        }
    }

    func requestLibraryAccess() {
        permissionAttempts += 1
        if MPMediaLibrary.authorizationStatus() == .notDetermined {
            MPMediaLibrary.requestAuthorization { [weak self] status in
                Task { @MainActor [weak self] in
                    guard let self = self else { return }
                    self.granted = status == .authorized
                    if status == .authorized {
                        self.loadLibrary()
                    }
                }
            }
        } else {
            refreshLibraryAccess()
        }
    }

    func handlePermissionRow() {
        if permissionAttempts >= 2 {
            openAppSettings()
        } else {
            requestLibraryAccess()
        }
    }

    private func openAppSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) {
            UIApplication.shared.open(url)
        }
    }

    private func loadLibrary() {
        Task { @MainActor [weak self] in
            let loaded = await Task.detached(priority: .userInitiated) {
                MusicLibrary.querySongs()
            }.value
            guard let self = self else { return }
            self.songs = loaded
            Diag.shared.i("MusicLibrary", "loaded \(loaded.count) songs")
        }
    }

    // MARK: Navigation

    func open(_ target: Screen) {
        nav.append(NavEntry(screen: target))
    }

    func goBack() {
        if nav.count > 1 {
            nav.removeLast()
        }
    }

    func replaceCurrent(_ target: Screen) {
        if nav.count > 1 {
            nav[nav.count - 1] = NavEntry(screen: target)
        } else {
            nav.append(NavEntry(screen: target))
        }
    }

    func beginInput(_ target: Screen) {
        keyboardVisible = true
        keyboardShift = false
        keyboardSymbols = false
        open(target)
    }

    /// Shows a message inside the iPod display instead of a modal dialog.
    func showNotice(
        title: String,
        message: String,
        confirmLabel: String = "OK",
        action: YouTubeNoticeAction = .none
    ) {
        let notice = Screen.youTubeNotice(
            title: title,
            message: message,
            confirmLabel: confirmLabel,
            action: action
        )
        if case .youTubeNotice = screen {
            nav[nav.count - 1] = NavEntry(screen: notice)
        } else {
            nav.append(NavEntry(screen: notice))
        }
    }

    func showYouTubeError(_ error: Error) {
        let message = (error as? LocalizedError)?.errorDescription?.nilIfBlank
            ?? error.localizedDescription.nilIfBlank
            ?? "Something went wrong talking to YouTube. Try again."
        showNotice(title: "YouTube Music", message: message)
    }

    func showApiKeyNeeded() {
        showNotice(
            title: "API Key Needed",
            message: "Playlist import uses the official YouTube Data API. " +
                "Add a free API key first — it stays on this device.",
            confirmLabel: "Set API Key",
            action: .setApiKey
        )
    }

    func clampRowIndex(rowCount: Int) {
        guard !nav.isEmpty else { return }
        var item = nav[nav.count - 1]
        if rowCount == 0 {
            item.index = 0
            item.start = 0
        } else if item.index >= rowCount {
            item.index = rowCount - 1
            item.start = max(item.index - 6 + 1, 0)
        }
        nav[nav.count - 1] = item
    }

    func onScroll(_ steps: Int, rowCount: Int) {
        guard !nav.isEmpty else { return }
        if case .coverFlow = screen {
            guard !albums.isEmpty else { return }
            var item = nav[nav.count - 1]
            item.index = min(max(item.index + steps, 0), albums.count - 1)
            nav[nav.count - 1] = item
        } else if screen != .nowPlaying && rowCount > 0 {
            var item = nav[nav.count - 1]
            item.index = min(max(item.index + steps, 0), rowCount - 1)
            if item.index < item.start {
                item.start = item.index
            } else if item.index >= item.start + 6 {
                item.start = item.index - 6 + 1
            }
            nav[nav.count - 1] = item
        }
    }

    // MARK: Playback actions

    func playQueue(_ list: [Song], index: Int, shuffle: Bool = false) {
        guard !list.isEmpty else { return }
        player.play(items: list, startIndex: index, shuffle: shuffle || shuffleEnabled)
        if screen != .nowPlaying {
            nav.append(NavEntry(screen: .nowPlaying))
        }
    }

    func asSong(_ track: YouTubeTrack, playlistId: String?) -> Song {
        Song(
            id: "ytm:\(track.videoId)",
            title: track.title,
            artist: track.artist,
            album: "YouTube Music",
            durationMs: track.durationMs,
            videoId: track.videoId,
            artworkUrl: track.thumbnailUrl,
            playlistId: playlistId
        )
    }

    func playYouTubeTracks(_ tracks: [YouTubeTrack], startIndex: Int, playlistId: String?) {
        guard !tracks.isEmpty else { return }
        let list = tracks.map { asSong($0, playlistId: playlistId) }
        let index = min(max(startIndex, 0), list.count - 1)
        player.play(items: list, startIndex: index, shuffle: shuffleEnabled)
        if screen != .nowPlaying {
            nav.append(NavEntry(screen: .nowPlaying))
        }
    }

    func onPlayPause() {
        if player.current == nil {
            if !songList.isEmpty {
                playQueue(songList, index: 0)
            } else if !granted {
                requestLibraryAccess()
            }
        } else {
            player.toggle()
        }
    }

    // MARK: YouTube Music playlist import

    private func saveYouTubePlaylists(_ playlists: [YouTubePlaylist]) {
        youtubePlaylists = playlists.sorted { $0.title.lowercased() < $1.title.lowercased() }
        youtubeStore.savePlaylists(youtubePlaylists)
    }

    func importPlaylist(_ raw: String) {
        guard let playlistId = YouTubeMusicApi.parsePlaylistId(raw) else {
            showNotice(
                title: "Import Playlist",
                message: "That doesn't look like a playlist link. Copy the playlist " +
                    "link from YouTube Music and try again."
            )
            return
        }
        if youtubeApiKey.trimmed.isEmpty {
            showApiKeyNeeded()
            return
        }
        let key = youtubeApiKey
        youtubeBusy = "Importing playlist…"
        Task { @MainActor [weak self] in
            defer { self?.youtubeBusy = nil }
            guard let self = self else { return }
            do {
                let playlist = try await YouTubeMusicApi.fetchPlaylist(
                    playlistId: playlistId,
                    apiKey: key
                )
                self.saveYouTubePlaylists(
                    self.youtubePlaylists.filter { $0.id != playlist.id } + [playlist]
                )
                let target = Screen.youTubePlaylistTracks(
                    playlistId: playlist.id,
                    title: playlist.title
                )
                if case .youTubeImportInput = self.screen {
                    self.replaceCurrent(target)
                } else {
                    self.open(target)
                }
            } catch {
                self.showYouTubeError(error)
            }
        }
    }

    func refreshPlaylist(_ playlist: YouTubePlaylist) {
        if youtubeApiKey.trimmed.isEmpty {
            showApiKeyNeeded()
            return
        }
        let key = youtubeApiKey
        youtubeBusy = "Refreshing playlist…"
        Task { @MainActor [weak self] in
            defer { self?.youtubeBusy = nil }
            guard let self = self else { return }
            do {
                let updated = try await YouTubeMusicApi.fetchPlaylist(
                    playlistId: playlist.id,
                    apiKey: key
                )
                self.saveYouTubePlaylists(
                    self.youtubePlaylists.map { $0.id == updated.id ? updated : $0 }
                )
                if let top = self.nav.last,
                   case let .youTubePlaylistTracks(playlistId, title) = top.screen,
                   playlistId == updated.id,
                   title != updated.title {
                    var replacement = NavEntry(
                        screen: .youTubePlaylistTracks(
                            playlistId: updated.id,
                            title: updated.title
                        )
                    )
                    replacement.index = top.index
                    replacement.start = top.start
                    self.nav[self.nav.count - 1] = replacement
                }
            } catch {
                self.showYouTubeError(error)
            }
        }
    }

    func removePlaylist(_ playlist: YouTubePlaylist) {
        saveYouTubePlaylists(youtubePlaylists.filter { $0.id != playlist.id })
        while nav.count > 1 {
            switch screen {
            case .youTubeRemoveConfirm:
                goBack()
            case .youTubePlaylistTracks(let playlistId, _):
                if playlistId == playlist.id { goBack() }
                return
            default:
                return
            }
        }
    }

    func saveYouTubeApiKey(_ key: String) {
        let trimmed = key.trimmed
        youtubeApiKey = trimmed
        youtubeStore.apiKey = trimmed
        apiKeyDraft = trimmed
        let goImport = !trimmed.isEmpty && promptImportAfterKey
        promptImportAfterKey = false
        if goImport {
            keyboardVisible = true
            keyboardShift = false
            keyboardSymbols = false
            replaceCurrent(.youTubeImportInput)
        } else {
            goBack()
        }
    }

    func handleNoticeConfirm(_ action: YouTubeNoticeAction) {
        switch action {
        case .none:
            goBack()
        case .setApiKey:
            promptImportAfterKey = true
            apiKeyDraft = youtubeApiKey
            keyboardVisible = true
            keyboardShift = false
            keyboardSymbols = false
            replaceCurrent(.youTubeApiKeyInput)
        case .openSong(let song):
            openYouTubeSongExternally(song)
            goBack()
        }
    }

    func cancelApiKeyEntry() {
        promptImportAfterKey = false
        goBack()
    }

    // MARK: Search

    func searchYouTube(_ raw: String) {
        if youtubeBusy != nil { return }
        let query = raw.trimmed
        if query.isEmpty {
            showNotice(title: "Search", message: "Type a song, artist, or album first.")
            return
        }
        youtubeBusy = "Searching YouTube Music…"
        Task { @MainActor [weak self] in
            defer { self?.youtubeBusy = nil }
            guard let self = self else { return }
            do {
                let results = try await YouTubeStreamClient.search(query: query)
                self.youtubeSearchResults = results
                if results.isEmpty {
                    self.showNotice(title: "Search", message: "No songs found for \"\(query)\".")
                } else {
                    let target = Screen.youTubeSearchResults(query: query)
                    if case .youTubeSearchInput = self.screen {
                        self.replaceCurrent(target)
                    } else if case .youTubeSearchResults = self.screen {
                        self.replaceCurrent(target)
                    } else {
                        self.open(target)
                    }
                }
            } catch {
                self.showYouTubeError(error)
            }
        }
    }

    // MARK: Signed-in library

    private func isAuthFailure(_ error: Error) -> Bool {
        if error is YouTubeAuthError { return true }
        let message = error.localizedDescription
        return message.range(of: "session", options: .caseInsensitive) != nil ||
            message.range(of: "sign in", options: .caseInsensitive) != nil
    }

    private func resetAccount() {
        YouTubeCookies.signOut()
        accountSignedIn = false
        accountExpired = false
        accountPlaylists = []
        accountTracks = [:]
    }

    private func expireAccount() {
        YouTubeCookies.markExpired()
        accountSignedIn = false
        accountExpired = true
    }

    func fetchAccountPlaylists(openAfterLoad: Bool, clearTracks: Bool = false) {
        if !YouTubeCookies.hasSavedSession() {
            accountSignedIn = false
            showNotice(
                title: "Your Playlists",
                message: YouTubeCookies.isExpired()
                    ? "Your Google session expired. Sign in again to see your playlists."
                    : "Sign in to YouTube Music to see the playlists in your library."
            )
            return
        }
        youtubeBusy = "Loading your playlists…"
        Task { @MainActor [weak self] in
            defer { self?.youtubeBusy = nil }
            guard let self = self else { return }
            var retried = false
            while true {
                do {
                    let loaded = try await YouTubeAccountService.libraryPlaylists()
                    YouTubeCookies.clearExpired()
                    self.accountSignedIn = true
                    self.accountExpired = false
                    self.accountPlaylists = loaded.sorted {
                        $0.title.lowercased() < $1.title.lowercased()
                    }
                    if clearTracks { self.accountTracks = [:] }
                    if openAfterLoad, self.screen != .youTubeAccountPlaylists {
                        self.open(.youTubeAccountPlaylists)
                    }
                    break
                } catch {
                    if !retried, self.isAuthFailure(error) {
                        let refreshed = await YouTubeCookies.refreshFromWebView()
                        if refreshed {
                            retried = true
                            continue
                        }
                    }
                    if self.isAuthFailure(error) { self.expireAccount() }
                    self.showYouTubeError(error)
                    break
                }
            }
        }
    }

    func openAccountPlaylist(_ playlist: YouTubePlaylist) {
        if accountTracks[playlist.id] != nil {
            open(.youTubeAccountTracks(playlistId: playlist.id, title: playlist.title))
            return
        }
        youtubeBusy = "Loading \(playlist.title)…"
        Task { @MainActor [weak self] in
            defer { self?.youtubeBusy = nil }
            guard let self = self else { return }
            var retried = false
            while true {
                do {
                    let tracks = try await YouTubeAccountService.playlistTracks(
                        playlistId: playlist.id
                    )
                    YouTubeCookies.clearExpired()
                    self.accountSignedIn = true
                    self.accountExpired = false
                    if tracks.isEmpty {
                        self.showNotice(
                            title: "Your Playlists",
                            message: "\"\(playlist.title)\" has no playable tracks."
                        )
                        break
                    }
                    self.accountTracks[playlist.id] = tracks
                    self.open(
                        .youTubeAccountTracks(playlistId: playlist.id, title: playlist.title)
                    )
                    break
                } catch {
                    if !retried, self.isAuthFailure(error) {
                        let refreshed = await YouTubeCookies.refreshFromWebView()
                        if refreshed {
                            retried = true
                            continue
                        }
                    }
                    if self.isAuthFailure(error) { self.expireAccount() }
                    self.showYouTubeError(error)
                    break
                }
            }
        }
    }

    func signOutAccount() {
        resetAccount()
        while nav.count > 1 {
            switch screen {
            case .youTubeAccountPlaylists, .youTubeAccountTracks:
                goBack()
            default:
                return
            }
        }
    }

    func beginSignIn() {
        showSignIn = true
    }

    func didSignIn(cookies: String) {
        YouTubeCookies.saveCookies(cookies)
        accountSignedIn = true
        accountExpired = false
        accountPlaylists = []
        accountTracks = [:]
        fetchAccountPlaylists(openAfterLoad: true)
    }

    func openYouTubeSongExternally(_ song: Song) {
        if player.isPlaying { player.pause() }
        guard let videoId = song.videoId else { return }
        if let playlistId = song.playlistId {
            YouTubeLinks.openTrack(videoId: videoId, playlistId: playlistId)
        } else {
            YouTubeLinks.openVideo(videoId: videoId)
        }
        player.clearStreamError()
    }

    func openYouTubeApp() {
        if player.isPlaying { player.pause() }
        YouTubeLinks.openApp()
    }

    func openPlaylistInYouTube(_ playlist: YouTubePlaylist) {
        if player.isPlaying { player.pause() }
        YouTubeLinks.openPlaylist(playlist.id)
    }

    // MARK: Update checks

    func checkForUpdate(announce: Bool) {
        if updateState == .checking { return }
        updateState = .checking
        Task { @MainActor [weak self] in
            guard let self = self else { return }
            do {
                let result = try await AppUpdate.check()
                self.updateState = result
                Diag.shared.i("Update", "check: \(result)")
                if announce {
                    switch result {
                    case .upToDate:
                        self.showNotice(
                            title: "You're Up to Date",
                            message: "iPod \(AppInfo.version) is the latest version."
                        )
                    case .available:
                        self.open(.update)
                    default:
                        break
                    }
                }
            } catch {
                Diag.shared.w("Update", "check failed: \(error.localizedDescription)")
                let message = (error as? LocalizedError)?.errorDescription?.nilIfBlank
                    ?? error.localizedDescription.nilIfBlank
                    ?? "Couldn't check for updates. Try again."
                self.updateState = announce ? .failed(message) : .idle
                if announce {
                    self.showNotice(title: "Update Check Failed", message: message)
                }
            }
        }
    }

    func openUpdatePage() {
        let url: String
        switch updateState {
        case .available(let release), .ready(let release):
            url = release.pageUrl
        default:
            url = AppUpdate.releasesPageUrl()
        }
        YouTubeLinks.openUrl(url)
    }
}
