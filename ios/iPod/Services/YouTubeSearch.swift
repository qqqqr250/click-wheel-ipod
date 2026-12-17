import Foundation

/// Guest YouTube Music client used for public song search. No account or API
/// key is required, and nothing is downloaded or cached.
enum YouTubeStreamClient {

    private static let browserUA = YouTubeHttp.userAgent
    private static let songsFilter = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
    private static let defaultWebKey = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
    private static let defaultWebVersion = "1.20261208.11.00"

    private static var webVersion = defaultWebVersion
    private static var webKey = defaultWebKey
    private static var configLoaded = false

    static func search(query: String) async throws -> [YouTubeTrack] {
        let clean = query.trimmed
        if clean.isEmpty { return [] }
        await ensureWebConfig()

        let body: [String: Any] = [
            "context": [
                "client": [
                    "clientName": "WEB_REMIX",
                    "clientVersion": webVersion,
                    "hl": "en",
                    "gl": "US",
                    "userAgent": browserUA,
                ],
            ],
            "query": clean,
            "params": songsFilter,
        ]
        guard let payload = try? JSONSerialization.data(withJSONObject: body) else {
            throw YouTubeError("Couldn't prepare the search request.")
        }

        let url = "https://music.youtube.com/youtubei/v1/search?key=\(webKey)&prettyPrint=false"
        let headers = [
            "Content-Type": "application/json",
            "User-Agent": browserUA,
            "X-YouTube-Client-Name": "67",
            "X-YouTube-Client-Version": webVersion,
            "Origin": "https://music.youtube.com",
            "Referer": "https://music.youtube.com/",
            "Accept-Language": "en-US,en;q=0.9",
            "Accept": "*/*",
        ]
        let (code, data) = try await YouTubeHttp.request(url: url, method: "POST", body: payload, headers: headers)
        guard (200...299).contains(code) else {
            throw YouTubeError("YouTube Music search failed (HTTP \(code)).")
        }
        guard let root = YouTubeHttp.jsonObject(data) else {
            throw YouTubeError("Unexpected response from YouTube Music. Try again.")
        }
        return parseSearchResults(root)
    }

    private static func ensureWebConfig() async {
        if configLoaded { return }
        configLoaded = true
        let headers = [
            "User-Agent": browserUA,
            "Accept-Language": "en-US,en;q=0.9",
        ]
        guard let response = try? await YouTubeHttp.request(
            url: "https://music.youtube.com/",
            headers: headers
        ), (200...299).contains(response.code) else {
            return
        }
        let html = String(data: response.data, encoding: .utf8) ?? ""
        if let version = firstMatch("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"", in: html),
           let value = version.nilIfBlank {
            webVersion = value
        }
        if let key = firstMatch("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([^\"]+)\"", in: html),
           let value = key.nilIfBlank {
            webKey = value
        }
    }

    // MARK: - Parsing

    private static func parseSearchResults(_ root: [String: Any]) -> [YouTubeTrack] {
        var items: [[String: Any]] = []
        collectSearchItems(root, into: &items)

        var seen = Set<String>()
        var tracks: [YouTubeTrack] = []
        for item in items {
            guard let videoId = findVideoId(item), seen.insert(videoId).inserted else { continue }
            let title = columnText(item, index: 0).nilIfBlank ?? "Untitled"
            let meta = columnText(item, index: 1)
            let artistPart = meta.components(separatedBy: "•").first ?? ""
            let artist = artistPart.trimmed.nilIfBlank ?? "YouTube Music"

            tracks.append(
                YouTubeTrack(
                    videoId: videoId,
                    title: title,
                    artist: artist,
                    position: tracks.count,
                    durationMs: parseDurationMs(meta),
                    thumbnailUrl: searchThumbnail(item)
                )
            )
            if tracks.count >= 40 { break }
        }
        return tracks
    }

    private static func collectSearchItems(_ value: Any, into out: inout [[String: Any]]) {
        if let dict = value as? [String: Any] {
            if let item = dict["musicResponsiveListItemRenderer"] as? [String: Any] {
                out.append(item)
            }
            for (_, child) in dict {
                collectSearchItems(child, into: &out)
            }
        } else if let array = value as? [Any] {
            for child in array {
                collectSearchItems(child, into: &out)
            }
        }
    }

    private static func findVideoId(_ value: Any?) -> String? {
        if let dict = value as? [String: Any] {
            if let endpoint = dict["watchEndpoint"] as? [String: Any] {
                let id = jsonString(endpoint["videoId"])
                if let value = id.nilIfBlank { return value }
            }
            for (_, child) in dict {
                if let found = findVideoId(child) { return found }
            }
        } else if let array = value as? [Any] {
            for child in array {
                if let found = findVideoId(child) { return found }
            }
        }
        return nil
    }

    private static func columnText(_ item: [String: Any], index: Int) -> String {
        guard let columns = item["flexColumns"] as? [[String: Any]],
              index < columns.count,
              let renderer = columns[index]["musicResponsiveListItemFlexColumnRenderer"] as? [String: Any],
              let text = renderer["text"] as? [String: Any] else {
            return ""
        }
        if let simple = jsonString(text["simpleText"]).nilIfBlank {
            return simple
        }
        guard let runs = text["runs"] as? [[String: Any]] else { return "" }
        return runs.map { jsonString($0["text"]) }.joined().trimmed
    }

    private static func searchThumbnail(_ item: [String: Any]) -> String? {
        guard let thumbnail = item["thumbnail"] as? [String: Any],
              let renderer = thumbnail["musicThumbnailRenderer"] as? [String: Any],
              let inner = renderer["thumbnail"] as? [String: Any],
              let thumbs = inner["thumbnails"] as? [[String: Any]] else {
            return nil
        }
        var best: String? = nil
        for thumb in thumbs {
            if let url = jsonString(thumb["url"]).nilIfBlank {
                best = url
            }
        }
        return best
    }

    private static func parseDurationMs(_ text: String) -> Double {
        guard let range = text.range(of: "(?:\\d{1,2}:)?\\d{1,2}:\\d{2}", options: .regularExpression) else {
            return 0
        }
        let parts = text[range].split(separator: ":").compactMap { Double($0) }
        if parts.isEmpty { return 0 }
        var seconds = 0.0
        for part in parts { seconds = seconds * 60 + part }
        return seconds * 1000.0
    }

    private static func firstMatch(_ pattern: String, in text: String) -> String? {
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        let range = NSRange(text.startIndex..., in: text)
        guard let match = regex.firstMatch(in: text, range: range),
              match.numberOfRanges > 1,
              let resultRange = Range(match.range(at: 1), in: text) else {
            return nil
        }
        return String(text[resultRange])
    }
}
