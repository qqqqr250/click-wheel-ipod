import UIKit

/// Opens YouTube Music links, falling back to Safari / the App Store when the
/// official app is not installed.
enum YouTubeLinks {

    static func openUrl(_ urlString: String) {
        guard let url = URL(string: urlString) else { return }
        Task { @MainActor in
            UIApplication.shared.open(url)
        }
    }

    static func openApp() {
        openUrl("https://music.youtube.com/")
    }

    static func openPlaylist(_ playlistId: String) {
        openUrl(YouTubeMusicApi.playlistUrl(playlistId))
    }

    static func openTrack(videoId: String, playlistId: String) {
        openUrl(YouTubeMusicApi.trackUrl(videoId: videoId, playlistId: playlistId))
    }

    static func openVideo(videoId: String) {
        openUrl(YouTubeMusicApi.videoUrl(videoId: videoId))
    }

    static func openApiConsole() {
        openUrl(AppInfo.apiConsoleUrl)
    }

    static func openRepo() {
        openUrl(AppInfo.repoUrl)
    }

    static func openLicense() {
        openUrl(AppInfo.licenseUrl)
    }

    static func openReleases() {
        openUrl(AppInfo.releasesUrl)
    }
}
