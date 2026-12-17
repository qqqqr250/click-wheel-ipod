import UIKit
import MediaPlayer

/// Loads and remembers album artwork for local songs and YouTube Music tracks.
@MainActor
final class ArtworkCache {
    static let shared = ArtworkCache()

    private let cache = NSCache<NSString, UIImage>()

    private init() {
        cache.countLimit = 120
    }

    func load(_ song: Song) async -> UIImage? {
        let key = song.artworkKey as NSString
        if let cached = cache.object(forKey: key) {
            return cached
        }
        let image: UIImage?
        if song.isRemote {
            image = await loadRemote(song)
        } else {
            image = loadLocal(song)
        }
        if let image {
            cache.setObject(image, forKey: key)
        }
        return image
    }

    private func loadRemote(_ song: Song) async -> UIImage? {
        var candidates: [String] = []
        if let url = song.artworkUrl, !url.isEmpty {
            candidates.append(url)
        }
        if let videoId = song.videoId, !videoId.isEmpty {
            candidates.append("https://i.ytimg.com/vi/\(videoId)/hqdefault.jpg")
        }

        for candidate in candidates {
            guard let url = URL(string: candidate) else { continue }
            var request = URLRequest(url: url)
            request.timeoutInterval = 15
            request.setValue(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) " +
                    "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1",
                forHTTPHeaderField: "User-Agent"
            )
            do {
                let (data, response) = try await URLSession.shared.data(for: request)
                if let http = response as? HTTPURLResponse,
                   !(200...299).contains(http.statusCode) {
                    continue
                }
                if let image = UIImage(data: data) {
                    return image
                }
            } catch {
                continue
            }
        }
        return nil
    }

    private func loadLocal(_ song: Song) -> UIImage? {
        song.mediaItem?.artwork?.image(at: CGSize(width: 600, height: 600))
    }
}
