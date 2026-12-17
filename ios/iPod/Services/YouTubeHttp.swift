import Foundation

struct YouTubeError: LocalizedError {
    let message: String

    init(_ message: String) {
        self.message = message
    }

    var errorDescription: String? { message }
}

struct YouTubeAuthError: LocalizedError {
    let message: String

    init(_ message: String) {
        self.message = message
    }

    var errorDescription: String? { message }
}

/// Small stateless HTTP helper for YouTube endpoints. It never uses
/// URLSession's shared cookie storage: cookies are attached explicitly only
/// where they belong, so nothing leaks to other hosts.
enum YouTubeHttp {
    static let userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/154.0.0.0 Safari/537.36"

    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.httpCookieStorage = nil
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 20
        config.timeoutIntervalForResource = 40
        return URLSession(configuration: config)
    }()

    static func request(
        url: String,
        method: String = "GET",
        body: Data? = nil,
        headers: [String: String] = [:]
    ) async throws -> (code: Int, data: Data) {
        guard let target = URL(string: url) else {
            throw YouTubeError("Invalid request URL.")
        }
        var request = URLRequest(url: target)
        request.httpMethod = method
        request.httpBody = body
        request.timeoutInterval = 25
        for (name, value) in headers where !value.isEmpty {
            request.setValue(value, forHTTPHeaderField: name)
        }
        do {
            let (data, response) = try await session.data(for: request)
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            return (code, data)
        } catch let error as URLError where error.code == .timedOut {
            throw YouTubeError("YouTube took too long to respond. Check your connection and try again.")
        } catch {
            throw YouTubeError("Can't reach YouTube. Check your internet connection.")
        }
    }

    static func jsonObject(_ data: Data) -> [String: Any]? {
        (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
    }
}

// MARK: - JSON helpers

func jsonString(_ value: Any?) -> String {
    if let string = value as? String { return string }
    if let number = value as? NSNumber { return number.stringValue }
    return ""
}

func jsonInt(_ value: Any?) -> Int {
    if let number = value as? NSNumber { return number.intValue }
    if let string = value as? String { return Int(string) ?? 0 }
    return 0
}

func jsonDouble(_ value: Any?) -> Double {
    if let number = value as? NSNumber { return number.doubleValue }
    if let string = value as? String { return Double(string) ?? 0 }
    return 0
}

extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
    var nilIfBlank: String? { trimmed.isEmpty ? nil : trimmed }
}

// MARK: - Local persistence for imported playlists and API key

final class YouTubeStore {
    private let defaults = UserDefaults.standard
    private let keyApi = "youtube_music.api_key"
    private let keyPlaylists = "youtube_music.playlists"

    var apiKey: String {
        get { defaults.string(forKey: keyApi) ?? "" }
        set { defaults.set(newValue, forKey: keyApi) }
    }

    func loadPlaylists() -> [YouTubePlaylist] {
        guard let data = defaults.data(forKey: keyPlaylists) else { return [] }
        return (try? JSONDecoder().decode([YouTubePlaylist].self, from: data)) ?? []
    }

    func savePlaylists(_ playlists: [YouTubePlaylist]) {
        if let data = try? JSONEncoder().encode(playlists) {
            defaults.set(data, forKey: keyPlaylists)
        }
    }
}
