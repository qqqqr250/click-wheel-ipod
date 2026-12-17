import Foundation

/// Client for the official YouTube Data API v3 (API key, no OAuth).
/// Used for importing public or unlisted playlists into the iPod.
enum YouTubeMusicApi {
    private static let base = "https://www.googleapis.com/youtube/v3"
    private static let maxTracks = 1000

    static func fetchPlaylist(playlistId: String, apiKey: String) async throws -> YouTubePlaylist {
        let headers = apiHeaders()

        let metaQuery = [
            URLQueryItem(name: "part", value: "snippet,contentDetails"),
            URLQueryItem(name: "maxResults", value: "1"),
            URLQueryItem(name: "id", value: playlistId),
            URLQueryItem(name: "key", value: apiKey),
        ]
        let meta = try await getJson(path: "/playlists", query: metaQuery, headers: headers)

        guard let metaItems = meta["items"] as? [[String: Any]], let metaItem = metaItems.first else {
            throw YouTubeError("Playlist not found. It must be public or unlisted.")
        }
        let snippet = metaItem["snippet"] as? [String: Any]
        let title = (jsonString(snippet?["title"]).nilIfBlank) ?? "YouTube Playlist"
        let channel = jsonString(snippet?["channelTitle"])
        let thumbnail = thumbnailUrl(snippet)

        var tracks: [YouTubeTrack] = []
        var pageToken: String? = nil
        var page = 0

        while page < 20 && tracks.count < maxTracks {
            var query = [
                URLQueryItem(name: "part", value: "snippet,contentDetails"),
                URLQueryItem(name: "maxResults", value: "50"),
                URLQueryItem(name: "playlistId", value: playlistId),
                URLQueryItem(name: "key", value: apiKey),
            ]
            if let token = pageToken {
                query.append(URLQueryItem(name: "pageToken", value: token))
            }
            let pageJson = try await getJson(path: "/playlistItems", query: query, headers: headers)
            let items = (pageJson["items"] as? [[String: Any]]) ?? []

            for item in items {
                guard let itemSnippet = item["snippet"] as? [String: Any] else { continue }
                let itemTitle = jsonString(itemSnippet["title"])
                if itemTitle == "Private video" || itemTitle == "Deleted video" { continue }

                var videoId = jsonString((itemSnippet["resourceId"] as? [String: Any])?["videoId"])
                if videoId.isEmpty {
                    videoId = jsonString((item["contentDetails"] as? [String: Any])?["videoId"])
                }
                if videoId.isEmpty { continue }

                var artist = jsonString(itemSnippet["videoOwnerChannelTitle"])
                if artist.isEmpty { artist = jsonString(itemSnippet["channelTitle"]) }
                if artist.isEmpty { artist = channel }
                if artist.isEmpty { artist = "YouTube" }

                let trackTitle = itemTitle.nilIfBlank ?? "Untitled"
                tracks.append(
                    YouTubeTrack(
                        videoId: videoId,
                        title: trackTitle,
                        artist: artist,
                        position: tracks.count,
                        durationMs: 0,
                        thumbnailUrl: thumbnailUrl(itemSnippet)
                    )
                )
                if tracks.count >= maxTracks { break }
            }

            if let next = jsonString(pageJson["nextPageToken"]).nilIfBlank {
                pageToken = next
                page += 1
            } else {
                break
            }
        }

        if tracks.isEmpty {
            throw YouTubeError("No playable videos found. The playlist may be empty or private.")
        }

        return YouTubePlaylist(
            id: playlistId,
            title: title,
            channelTitle: channel,
            thumbnailUrl: thumbnail,
            tracks: tracks
        )
    }

    /// Accepts a YouTube / YouTube Music playlist URL, a `list=` value or a raw id.
    static func parsePlaylistId(_ input: String) -> String? {
        let text = input.trimmed
        if text.isEmpty { return nil }
        let pattern = "^[A-Za-z0-9_-]{10,64}$"

        func matches(_ value: String) -> Bool {
            value.range(of: pattern, options: .regularExpression) != nil
        }

        let direct = text.hasPrefix("list=")
            ? String(text.dropFirst("list=".count)).trimmed
            : text
        if matches(direct) { return direct }

        let urlText: String
        if let range = text.range(of: "https?://\\S+", options: .regularExpression) {
            urlText = String(text[range])
        } else {
            urlText = text
        }
        if let components = URLComponents(string: urlText),
           let list = components.queryItems?.first(where: { $0.name == "list" })?.value,
           matches(list) {
            return list
        }
        return nil
    }

    static func playlistUrl(_ playlistId: String) -> String {
        let encoded = playlistId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? playlistId
        return "https://music.youtube.com/playlist?list=\(encoded)"
    }

    static func trackUrl(videoId: String, playlistId: String) -> String {
        let encodedVideo = videoId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? videoId
        let encodedList = playlistId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? playlistId
        return "https://music.youtube.com/watch?v=\(encodedVideo)&list=\(encodedList)"
    }

    static func videoUrl(videoId: String) -> String {
        let encoded = videoId.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? videoId
        return "https://music.youtube.com/watch?v=\(encoded)"
    }

    // MARK: - HTTP

    private static func apiHeaders() -> [String: String] {
        let bundleId = Bundle.main.bundleIdentifier ?? "com.ipod.player"
        return [
            "Accept": "application/json",
            "X-Ios-Bundle-Identifier": bundleId,
        ]
    }

    private static func buildUrl(path: String, query: [URLQueryItem]) -> String {
        var components = URLComponents(string: base + path)
        components?.queryItems = query
        return components?.url?.absoluteString ?? (base + path)
    }

    private static func getJson(
        path: String,
        query: [URLQueryItem],
        headers: [String: String]
    ) async throws -> [String: Any] {
        let url = buildUrl(path: path, query: query)
        let result = try await YouTubeHttp.request(url: url, headers: headers)
        if !(200...299).contains(result.code) {
            throw YouTubeError(friendlyError(code: result.code, body: result.data))
        }
        guard let json = YouTubeHttp.jsonObject(result.data) else {
            throw YouTubeError("Unexpected response from YouTube. Try again.")
        }
        return json
    }

    private static func friendlyError(code: Int, body: Data) -> String {
        let root = YouTubeHttp.jsonObject(body)
        let error = root?["error"] as? [String: Any]
        let message = jsonString(error?["message"])
        let errors = error?["errors"] as? [[String: Any]]
        let reason = jsonString(errors?.first?["reason"])

        if reason == "keyInvalid" || message.localizedCaseInsensitiveContains("API key not valid") {
            return "API key not valid. Open Settings → YouTube Music to check it."
        }
        if reason == "quotaExceeded" || reason == "dailyLimitExceeded" {
            return "YouTube API quota exceeded. Try again later or use another API key."
        }
        if message.localizedCaseInsensitiveContains("blocked") ||
            message.localizedCaseInsensitiveContains("restricted") {
            return "This API key can't be used from this app. Check its iOS app restriction, " +
                "or remove the application restriction in Google Cloud."
        }
        if code == 403 {
            return "YouTube denied access. The playlist must be public or unlisted, and the " +
                "YouTube Data API v3 must be enabled for the key."
        }
        if code == 404 {
            return "Playlist not found. Check the link and make sure it is public or unlisted."
        }
        if code == 400 {
            return message.nilIfBlank ?? "YouTube rejected the request. Check the playlist link and API key."
        }
        return message.nilIfBlank ?? "YouTube request failed (HTTP \(code))."
    }

    private static func thumbnailUrl(_ snippet: [String: Any]?) -> String? {
        guard let thumbnails = snippet?["thumbnails"] as? [String: Any] else { return nil }
        for key in ["medium", "high", "default"] {
            let url = jsonString((thumbnails[key] as? [String: Any])?["url"])
            if let value = url.nilIfBlank { return value }
        }
        return nil
    }
}
