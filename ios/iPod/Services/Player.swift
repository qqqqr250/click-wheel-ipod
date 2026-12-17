import AVFoundation
import Combine
import Foundation
import MediaPlayer
import UIKit

/// A playable audio stream resolved from YouTube Music.
struct RemoteAudio {
    let url: String
    let durationMs: Double
    let title: String
    let artist: String
    let thumbnailUrl: String?
}

/// Owns the single AVPlayer and publishes playback state to SwiftUI.
/// Every method is expected to be called on the main actor.
@MainActor
final class Player: NSObject, ObservableObject {

    static let shared = Player()

    private static let streamHeaders: [String: String] = [
        "User-Agent":
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/26.0 Safari/605.1.15",
        "Referer": "https://www.youtube.com/",
        "Origin": "https://www.youtube.com",
    ]

    @Published private(set) var current: Song?
    @Published private(set) var isPlaying = false
    @Published private(set) var isLoading = false
    @Published var streamError: StreamError?
    @Published private(set) var positionMs: Double = 0
    @Published private(set) var durationMs: Double = 0
    @Published private(set) var queue: [Song] = []
    @Published private(set) var shuffled = false
    @Published var repeatMode: RepeatMode = .off
    @Published private(set) var sleepTimer: SleepTimerOption = .off
    @Published private(set) var sleepRemainingMs: Double = 0

    /// Resolves a fresh audio URL for a remote track. Set by the app model.
    var streamResolver: ((Song, Bool) async throws -> RemoteAudio)?

    private var avPlayer: AVPlayer?
    private var cancellables = Set<AnyCancellable>()
    private var timeObserver: Any?
    private var queueIndex = -1
    private var streamToken = 0
    private var sleepTask: Task<Void, Never>?
    private var interruptionObserver: NSObjectProtocol?
    private var routeObserver: NSObjectProtocol?
    private var shouldResumeAfterInterruption = false

    private override init() {
        super.init()
        configureAudioSession()
        installRemoteCommands()
        installAudioObservers()
    }

    // MARK: - Public controls

    func play(items: [Song], startIndex: Int, shuffle: Bool = false) {
        guard !items.isEmpty else { return }
        let list = shuffle ? items.shuffled() : items
        let index = shuffle ? 0 : min(max(startIndex, 0), items.count - 1)
        queue = list
        shuffled = shuffle
        startAt(index)
    }

    func toggle() {
        guard avPlayer != nil else {
            if isLoading { return }
            if queueIndex >= 0 && !queue.isEmpty {
                startAt(queueIndex)
            } else if !queue.isEmpty {
                startAt(0)
            }
            return
        }
        if isPlaying {
            pause()
        } else {
            resume()
        }
    }

    func resume() {
        guard let player = avPlayer else { return }
        activateAudioSession()
        player.play()
        isPlaying = true
        startTicker()
        updateNowPlayingInfo()
    }

    func pause() {
        avPlayer?.pause()
        isPlaying = false
        stopTicker()
        updateNowPlayingInfo()
    }

    func next() {
        guard !queue.isEmpty else { return }
        startAt((queueIndex + 1) % queue.count)
    }

    func previous() {
        // Like the iPod: restart the track when we are well into it.
        if positionMs > 3000 {
            seekTo(ms: 0)
            return
        }
        guard !queue.isEmpty else { return }
        startAt((queueIndex - 1 + queue.count) % queue.count)
    }

    func seekTo(ms: Double) {
        let target = max(ms, 0)
        positionMs = target
        guard let player = avPlayer else { return }
        let time = CMTime(seconds: target / 1000.0, preferredTimescale: 600)
        player.seek(to: time, toleranceBefore: .zero, toleranceAfter: .zero)
        updateNowPlayingInfo()
    }

    func setSleepTimer(_ option: SleepTimerOption) {
        sleepTask?.cancel()
        sleepTask = nil
        sleepTimer = option
        sleepRemainingMs = 0
        guard option.minutes > 0 else { return }

        let total = Double(option.minutes) * 60_000.0
        let started = Date()
        sleepRemainingMs = total
        sleepTask = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 500_000_000)
                guard let self = self else { return }
                guard !Task.isCancelled else { return }
                let left = total - Date().timeIntervalSince(started) * 1000.0
                self.sleepRemainingMs = max(left, 0)
                if left <= 0 {
                    self.sleepTask = nil
                    self.sleepTimer = .off
                    self.sleepRemainingMs = 0
                    self.pause()
                    return
                }
            }
        }
    }

    func clearStreamError() {
        streamError = nil
    }

    // MARK: - Starting tracks

    private func startAt(_ index: Int) {
        guard queue.indices.contains(index) else { return }
        let song = queue[index]
        queueIndex = index
        streamToken += 1
        let token = streamToken

        releasePlayer()
        current = song
        positionMs = 0
        durationMs = song.durationMs
        isPlaying = false
        isLoading = false
        streamError = nil
        updateNowPlayingInfo()

        if song.isRemote {
            loadRemote(song, token: token, forceDirect: false)
        } else if let url = song.assetURL {
            prepare(song, url: url, headers: nil, token: token)
        } else if let item = song.mediaItem, let url = item.assetURL {
            prepare(song, url: url, headers: nil, token: token)
        } else {
            streamError = StreamError(song: song, message: "Can't play this track.")
        }
    }

    private func loadRemote(_ song: Song, token: Int, forceDirect: Bool) {
        Diag.shared.i("Player", "resolve \"\(song.title)\" direct=\(forceDirect)")
        guard let resolver = streamResolver else {
            Diag.shared.w("Player", "no stream resolver installed")
            isLoading = false
            streamError = StreamError(song: song, message: "YouTube Music playback isn't ready. Try again.")
            return
        }
        isLoading = true

        Task { @MainActor [weak self] in
            guard let self = self else { return }
            do {
                let audio = try await resolver(song, forceDirect)
                guard token == self.streamToken, self.current?.id == song.id else { return }
                self.isLoading = false
                if audio.durationMs > 0 {
                    self.durationMs = audio.durationMs
                    self.updateNowPlayingInfo()
                }
                guard let url = URL(string: audio.url), !audio.url.isEmpty else {
                    self.failRemote(song: song, token: token, forceDirect: forceDirect,
                                    message: "YouTube returned an invalid audio stream.")
                    return
                }
                self.prepare(song, url: url, headers: Self.streamHeaders, token: token)
            } catch {
                guard token == self.streamToken, self.current?.id == song.id else { return }
                self.isLoading = false
                if !forceDirect {
                    Diag.shared.w(
                        "Player",
                        "direct stream failed, retrying once: \(error.localizedDescription)"
                    )
                    self.loadRemote(song, token: token, forceDirect: true)
                    return
                }
                self.failRemote(song: song, token: token, forceDirect: true,
                                message: error.localizedDescription)
            }
        }
    }

    private func failRemote(song: Song, token: Int, forceDirect: Bool, message: String) {
        guard token == streamToken, current?.id == song.id else { return }
        let clean = message.nilIfBlank ?? "Can't play this track from YouTube Music."
        Diag.shared.w("Player", "playback failed: \(clean)")
        isPlaying = false
        isLoading = false
        streamError = StreamError(song: song, message: clean)
    }

    private func prepare(song: Song, url: URL, headers: [String: String]?, token: Int) {
        releasePlayer()
        let asset: AVURLAsset
        if let headers = headers, !headers.isEmpty {
            asset = AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
        } else {
            asset = AVURLAsset(url: url)
        }
        let item = AVPlayerItem(asset: asset)
        let player = AVPlayer(playerItem: item)
        player.automaticallyWaitsToMinimizeStalling = true
        avPlayer = player

        item.publisher(for: \.status)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] status in
                guard let self = self, token == self.streamToken else { return }
                switch status {
                case .readyToPlay:
                    let seconds = item.duration.seconds
                    let ms = seconds.isFinite && seconds > 0 ? seconds * 1000.0 : self.durationMs
                    Diag.shared.i("Player", "playing \(song.title) (\(Int(ms)) ms)")
                    self.isLoading = false
                    if ms > 0 { self.durationMs = ms }
                    self.activateAudioSession()
                    player.play()
                    self.isPlaying = true
                    self.startTicker()
                    self.updateNowPlayingInfo()
                case .failed:
                    self.handleItemFailure(song: song, token: token, message: item.error?.localizedDescription)
                default:
                    break
                }
            }
            .store(in: &cancellables)

        NotificationCenter.default.publisher(for: .AVPlayerItemDidPlayToEndTime, object: item)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in
                self?.handleCompletion(song: song, token: token)
            }
            .store(in: &cancellables)

        NotificationCenter.default.publisher(for: .AVPlayerItemFailedToPlayToEndTime, object: item)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] note in
                let error = note.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error
                self?.handleItemFailure(song: song, token: token, message: error?.localizedDescription)
            }
            .store(in: &cancellables)

        // Watch for stalled playback on streams.
        player.publisher(for: \.timeControlStatus)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] status in
                guard let self = self, token == self.streamToken, song.isRemote else { return }
                if status == .waitingToPlayAtSpecifiedRate {
                    self.isLoading = true
                } else if status == .playing {
                    self.isLoading = false
                }
            }
            .store(in: &cancellables)
    }

    private func handleItemFailure(song: Song, token: Int, message: String?) {
        guard token == streamToken else { return }
        let detail = message?.nilIfBlank
        Diag.shared.w("Player", "item failed on \(song.title): \(detail ?? "unknown error")")
        isPlaying = false
        isLoading = false
        stopTicker()
        guard song.isRemote else {
            updateNowPlayingInfo()
            return
        }
        streamError = StreamError(
            song: song,
            message: detail ?? "YouTube Music stopped this track."
        )
    }

    private func handleCompletion(song: Song, token: Int) {
        guard token == streamToken else { return }
        if sleepTimer == .endOfTrack {
            sleepTimer = .off
            isPlaying = false
            positionMs = durationMs
            stopTicker()
            updateNowPlayingInfo()
            return
        }
        switch repeatMode {
        case .one:
            if song.isRemote {
                // Remote streams may not seek reliably; resolve a fresh URL.
                startAt(queueIndex)
            } else {
                avPlayer?.seek(to: .zero)
                avPlayer?.play()
                isPlaying = true
                positionMs = 0
                startTicker()
                updateNowPlayingInfo()
            }
        case .all:
            next()
        case .off:
            if queueIndex >= queue.count - 1 {
                isPlaying = false
                positionMs = durationMs
                stopTicker()
                updateNowPlayingInfo()
            } else {
                next()
            }
        }
    }

    private func releasePlayer() {
        stopTicker()
        cancellables.removeAll()
        avPlayer?.pause()
        avPlayer = nil
    }

    // MARK: - Ticker

    private func startTicker() {
        guard timeObserver == nil, let player = avPlayer else { return }
        let interval = CMTime(seconds: 0.4, preferredTimescale: 600)
        timeObserver = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            Task { @MainActor [weak self] in
                guard let self = self, let p = self.avPlayer else { return }
                let ms = time.seconds * 1000.0
                if ms.isFinite {
                    let cap = self.durationMs > 0 ? self.durationMs : ms
                    self.positionMs = max(0, min(ms, cap))
                }
                if let duration = p.currentItem?.duration, duration.isNumeric, duration.seconds > 0 {
                    self.durationMs = duration.seconds * 1000.0
                }
            }
        }
    }

    private func stopTicker() {
        if let observer = timeObserver, let player = avPlayer {
            player.removeTimeObserver(observer)
        }
        timeObserver = nil
    }

    // MARK: - Audio session, interruptions, remote commands

    private func configureAudioSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, options: [])
    }

    private func activateAudioSession() {
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    private func installAudioObservers() {
        let center = NotificationCenter.default
        interruptionObserver = center.addObserver(
            forName: AVAudioSession.interruptionNotification,
            object: nil,
            queue: .main
        ) { [weak self] note in
            Task { @MainActor [weak self] in
                guard let self = self else { return }
                guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                      let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
                if type == .began {
                    self.shouldResumeAfterInterruption = self.isPlaying
                    if self.isPlaying { self.pause() }
                } else if type == .ended {
                    let optionsRaw = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
                    let options = AVAudioSession.InterruptionOptions(rawValue: optionsRaw)
                    if self.shouldResumeAfterInterruption && options.contains(.shouldResume) {
                        self.resume()
                    }
                    self.shouldResumeAfterInterruption = false
                }
            }
        }
        routeObserver = center.addObserver(
            forName: AVAudioSession.routeChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] note in
            Task { @MainActor [weak self] in
                guard let self = self else { return }
                guard let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
                      let reason = AVAudioSession.RouteChangeReason(rawValue: raw) else { return }
                if reason == .oldDeviceUnavailable && self.isPlaying {
                    self.pause()
                }
            }
        }
    }

    private func installRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.isEnabled = true
        center.pauseCommand.isEnabled = true
        center.togglePlayPauseCommand.isEnabled = true
        center.nextTrackCommand.isEnabled = true
        center.previousTrackCommand.isEnabled = true
        center.changePlaybackPositionCommand.isEnabled = true

        center.playCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in self?.resume() }
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in self?.pause() }
            return .success
        }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in self?.toggle() }
            return .success
        }
        center.nextTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in self?.next() }
            return .success
        }
        center.previousTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in self?.previous() }
            return .success
        }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let position = event as? MPChangePlaybackPositionCommandEvent else {
                return .commandFailed
            }
            let ms = position.positionTime * 1000.0
            Task { @MainActor [weak self] in self?.seekTo(ms: ms) }
            return .success
        }
    }

    private func updateNowPlayingInfo() {
        let infoCenter = MPNowPlayingInfoCenter.default()
        guard let song = current else {
            infoCenter.nowPlayingInfo = nil
            return
        }
        let info: [String: Any] = [
            MPMediaItemPropertyTitle: song.title,
            MPMediaItemPropertyArtist: song.artist,
            MPMediaItemPropertyAlbumTitle: song.album,
            MPMediaItemPropertyPlaybackDuration: durationMs / 1000.0,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: positionMs / 1000.0,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1.0 : 0.0,
        ]
        infoCenter.nowPlayingInfo = info

        let key = song.artworkKey
        Task { @MainActor [weak self] in
            guard let image = await ArtworkCache.shared.load(song) else { return }
            guard let self = self, self.current?.artworkKey == key else { return }
            guard var latest = infoCenter.nowPlayingInfo else { return }
            latest[MPMediaItemPropertyArtwork] = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            infoCenter.nowPlayingInfo = latest
        }
    }
}
