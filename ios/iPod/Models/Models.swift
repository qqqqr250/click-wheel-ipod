import Foundation
import MediaPlayer
import SwiftUI

// MARK: - Local & remote songs

struct Song: Identifiable, Equatable {
    let id: String
    let title: String
    let artist: String
    let album: String
    let durationMs: Double
    let videoId: String?
    let artworkUrl: String?
    let playlistId: String?
    let assetURL: URL?
    let mediaItem: MPMediaItem?

    init(
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Double,
        videoId: String? = nil,
        artworkUrl: String? = nil,
        playlistId: String? = nil,
        assetURL: URL? = nil,
        mediaItem: MPMediaItem? = nil
    ) {
        self.id = id
        self.title = title
        self.artist = artist
        self.album = album
        self.durationMs = durationMs
        self.videoId = videoId
        self.artworkUrl = artworkUrl
        self.playlistId = playlistId
        self.assetURL = assetURL
        self.mediaItem = mediaItem
    }

    var isRemote: Bool { videoId != nil }

    var artworkKey: String {
        if let url = artworkUrl, !url.isEmpty { return url }
        return "song:\(id):\(videoId ?? "")"
    }

    static func == (lhs: Song, rhs: Song) -> Bool {
        lhs.id == rhs.id && lhs.videoId == rhs.videoId
    }
}

struct Album: Identifiable, Equatable {
    let id: String
    let title: String
    let artist: String
    let songs: [Song]
}

// MARK: - YouTube Music models

struct YouTubeTrack: Codable, Identifiable, Equatable {
    let videoId: String
    let title: String
    let artist: String
    let position: Int
    let durationMs: Double
    let thumbnailUrl: String?

    var id: String { videoId }

    init(
        videoId: String,
        title: String,
        artist: String,
        position: Int,
        durationMs: Double = 0,
        thumbnailUrl: String? = nil
    ) {
        self.videoId = videoId
        self.title = title
        self.artist = artist
        self.position = position
        self.durationMs = durationMs
        self.thumbnailUrl = thumbnailUrl
    }
}

struct YouTubePlaylist: Codable, Identifiable, Equatable {
    let id: String
    let title: String
    let channelTitle: String
    let thumbnailUrl: String?
    let tracks: [YouTubeTrack]

    init(
        id: String,
        title: String,
        channelTitle: String,
        thumbnailUrl: String?,
        tracks: [YouTubeTrack]
    ) {
        self.id = id
        self.title = title
        self.channelTitle = channelTitle
        self.thumbnailUrl = thumbnailUrl
        self.tracks = tracks
    }
}

enum YouTubeNoticeAction: Equatable {
    case none
    case setApiKey
    case openSong(Song)
}

// MARK: - Playback options

enum RepeatMode: String, CaseIterable, Identifiable {
    case off, all, one

    var id: String { rawValue }

    var label: String {
        switch self {
        case .off: return "Off"
        case .all: return "All"
        case .one: return "One"
        }
    }
}

enum SleepTimerOption: String, CaseIterable, Identifiable {
    case off
    case min15
    case min30
    case min45
    case min60
    case endOfTrack

    var id: String { rawValue }

    var label: String {
        switch self {
        case .off: return "Off"
        case .min15: return "15 min"
        case .min30: return "30 min"
        case .min45: return "45 min"
        case .min60: return "60 min"
        case .endOfTrack: return "End of track"
        }
    }

    var minutes: Int {
        switch self {
        case .off, .endOfTrack: return 0
        case .min15: return 15
        case .min30: return 30
        case .min45: return 45
        case .min60: return 60
        }
    }
}

struct StreamError: Equatable {
    let song: Song
    let message: String
}

// MARK: - Updates

struct UpdateRelease: Equatable {
    let version: String
    let pageUrl: String
    let assetName: String
    let sizeBytes: Int64
}

enum UpdateState: Equatable {
    case idle
    case checking
    case upToDate
    case available(UpdateRelease)
    case ready(UpdateRelease)
    case failed(String)
}

// MARK: - Helpers

enum AppInfo {
    static let version: String =
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0.0"
    static let build: String =
        (Bundle.main.infoDictionary?["CFBundleVersion"] as? String) ?? "1"
    static let repoUrl = "https://github.com/qqqqr250/click-wheel-ipod"
    static let releasesUrl = "https://github.com/qqqqr250/click-wheel-ipod/releases"
    static let licenseUrl = "https://github.com/qqqqr250/click-wheel-ipod/blob/main/LICENSE"
    static let apiConsoleUrl = "https://console.cloud.google.com/apis/credentials"
}

func countLabel(_ count: Int) -> String {
    switch count {
    case 0: return "None"
    case 1: return "1 item"
    default: return "\(count) items"
    }
}

func formatTime(_ ms: Double) -> String {
    let total = max(Int(ms / 1000), 0)
    return String(format: "%ld:%02ld", total / 60, total % 60)
}

func sleepCountdown(_ ms: Double) -> String {
    let total = max(Int(ms / 1000), 0)
    return String(format: "%ld:%02ld", total / 60, total % 60)
}

func formatUpdateSize(_ bytes: Int64) -> String {
    guard bytes > 0 else { return "" }
    let mb = Double(bytes) / 1_048_576.0
    if mb >= 10 { return String(format: "%.0f MB", mb) }
    return String(format: "%.1f MB", mb)
}

func getVersionParts(_ version: String) -> [Int] {
    version
        .trimmingCharacters(in: CharacterSet(charactersIn: "vV"))
        .split(separator: ".")
        .map { part in
            Int(part.prefix { $0.isNumber }) ?? 0
        }
}

func isVersionNewer(_ candidate: String, than current: String) -> Bool {
    let a = getVersionParts(candidate)
    let b = getVersionParts(current)
    let count = max(a.count, b.count)
    for i in 0..<count {
        let x = i < a.count ? a[i] : 0
        let y = i < b.count ? b[i] : 0
        if x != y { return x > y }
    }
    return false
}

func updateSubtitle(_ state: UpdateState) -> String {
    switch state {
    case .idle: return "Check for updates"
    case .checking: return "Checking…"
    case .upToDate: return "Up to date"
    case .available(let release): return "Version \(release.version) available"
    case .ready(let release): return "Get \(release.version) on GitHub"
    case .failed: return "Check failed — tap to retry"
    }
}
