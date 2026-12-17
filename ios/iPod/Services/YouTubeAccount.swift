import Foundation

/// Reads the signed-in user's own YouTube Music library through the same web
/// endpoints the Music site uses. The saved cookie header is the Google web
/// session captured by the in-app sign-in page and is only sent to
/// music.youtube.com.
enum YouTubeAccountService {

    private static let browseUrl =
        "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false&alt=json" +
        "&key=AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
    private static let likedPlaylists = "FEmusic_liked_playlists"
    private static let maxPages = 20
    private static let maxTracks = 2000
    private static let clientName = "67"
    private static let userAgent = YouTubeHttp.userAgent

    struct WebConfig {
        let version: String
        let visitorData: String
    }

    // MARK: - Public requests

    static func libraryPlaylists() async throws -> [YouTubePlaylist] {
        try await withFreshSession { cookies, config in
            try await loadLibrary(cookies: cookies, config: config)
        }
    }

    static func playlistTracks(playlistId: String) async throws -> [YouTubeTrack] {
        try await withFreshSession { cookies, config in
            try await loadPlaylist(cookies: cookies, config: config, playlistId: playlistId)
        }
    }

    private static func withFreshSession<T>(
        _ block: (String, WebConfig) async throws -> T
    ) async throws -> T {
        var cookies = try requireCookies()
        var config = await loadWebConfig(cookies: cookies)
        do {
            let result = try await block(cookies, config)
            YouTubeCookies.clearExpired()
            return result
        } catch let error as YouTubeAuthError {
            let fresh = await YouTubeCookies.harvestFromWebView()
            guard YouTubeCookies.hasSession(fresh), fresh != cookies else {
                throw error
            }
            YouTubeCookies.saveCookies(fresh)
            cookies = fresh
            config = await loadWebConfig(cookies: cookies)
            Diag.shared.i("YouTubeAccount", "retrying with fresh WebView cookies")
            let result = try await block(cookies, config)
            YouTubeCookies.clearExpired()
            return result
        }
    }

    private static func requireCookies() throws -> String {
        let cookies = YouTubeCookies.savedCookies()
        if !YouTubeCookies.hasSession(cookies) {
            throw YouTubeError("Sign in to YouTube Music first.")
        }
        return cookies
    }

    // MARK: - Library & playlist loading

    private static func loadLibrary(
        cookies: String,
        config: WebConfig
    ) async throws -> [YouTubePlaylist] {
        var playlists: [String: YouTubePlaylist] = [:]
        var seenTokens = Set<String>()
        var page = try await browse(cookies: cookies, config: config, request: ["browseId": likedPlaylists])
        var pages = 0

        while pages < maxPages {
            let before = playlists.count
            collectPlaylistCards(page, into: &playlists)
            if pages == 0 {
                Diag.shared.i(
                    "YouTubeAccount",
                    "library response: signed_in=\(signedInFlag(page) ?? "?") " +
                        "client=\(config.version) entries=\(playlists.count)"
                )
                if playlists.isEmpty && signedInFlag(page) == "0" {
                    Diag.shared.w(
                        "YouTubeAccount",
                        "library rejected: signed_in=0 cookies=\(YouTubeCookies.cookieNames(cookies))"
                    )
                    throw YouTubeAuthError(
                        "Google did not accept the saved session. " +
                            "Try Refresh again, or sign in again."
                    )
                }
            }
            if playlists.count == before { break }
            guard let token = findContinuation(page),
                  seenTokens.insert(token).inserted else {
                break
            }
            page = try await browse(cookies: cookies, config: config, request: ["continuation": token])
            pages += 1
        }

        Diag.shared.i(
            "YouTubeAccount",
            "library playlists=\(playlists.count) pages=\(pages + 1)"
        )
        return Array(playlists.values)
    }

    private static func loadPlaylist(
        cookies: String,
        config: WebConfig,
        playlistId: String
    ) async throws -> [YouTubeTrack] {
        let id = playlistId.hasPrefix("VL") ? String(playlistId.dropFirst(2)) : playlistId
        let browseId = "VL\(id)"
        var tracks: [String: YouTubeTrack] = [:]
        var seenTokens = Set<String>()
        var page = try await browse(cookies: cookies, config: config, request: ["browseId": browseId])
        var pages = 0

        while pages < maxPages && tracks.count < maxTracks {
            let before = tracks.count
            let scope: Any = pages == 0 ? (findPlaylistShelf(page) ?? page) : page
            collectTrackCards(scope, into: &tracks)
            if tracks.count >= maxTracks || tracks.count == before { break }
            guard let token = findContinuation(scope) ?? findContinuation(page),
                  seenTokens.insert(token).inserted else {
                break
            }
            page = try await browse(cookies: cookies, config: config, request: ["continuation": token])
            pages += 1
        }

        if pages == 0 && tracks.isEmpty && signedInFlag(page) == "0" {
            Diag.shared.w(
                "YouTubeAccount",
                "playlist \(id) rejected: signed_in=0 cookies=\(YouTubeCookies.cookieNames(cookies))"
            )
            throw YouTubeAuthError(
                "Google did not accept the saved session. Try again, or sign in again."
            )
        }

        Diag.shared.i(
            "YouTubeAccount",
            "playlist \(id) tracks=\(tracks.count) pages=\(pages + 1)"
        )
        return Array(tracks.values)
    }

    // MARK: - HTTP

    private static func loadWebConfig(cookies: String) async -> WebConfig {
        var body = ""
        let headers = [
            "User-Agent": userAgent,
            "Accept-Language": "en-US,en;q=0.9",
            "Cookie": YouTubeCookies.requestCookies(cookies),
        ]
        if let response = try? await YouTubeHttp.request(
            url: "https://music.youtube.com/",
            headers: headers
        ), (200...299).contains(response.code) {
            body = String(data: response.data, encoding: .utf8) ?? ""
        }
        let rawVersion = firstMatch("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"", in: body) ?? ""
        let version = rawVersion.nilIfBlank ?? defaultVersion()
        let visitor = firstMatch("\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"", in: body) ?? ""
        return WebConfig(version: version, visitorData: visitor)
    }

    private static func browse(
        cookies: String,
        config: WebConfig,
        request: [String: Any]
    ) async throws -> [String: Any] {
        var payload = request
        payload["context"] = [
            "client": [
                "clientName": "WEB_REMIX",
                "clientVersion": config.version,
                "hl": "en",
                "gl": "US",
                "visitorData": config.visitorData,
                "userAgent": userAgent,
            ],
        ]
        guard let body = try? JSONSerialization.data(withJSONObject: payload, options: []) else {
            throw YouTubeError("Unexpected response from YouTube Music. Try again.")
        }

        let encodedVisitor = config.visitorData
            .addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? config.visitorData
        var headers: [String: String] = [
            "Content-Type": "application/json; charset=UTF-8",
            "User-Agent": userAgent,
            "Accept-Language": "en-US,en;q=0.9",
            "X-YouTube-Client-Name": clientName,
            "X-YouTube-Client-Version": config.version,
            "X-Goog-Visitor-Id": encodedVisitor,
            "Origin": "https://music.youtube.com",
            "X-Origin": "https://music.youtube.com",
            "Referer": "https://music.youtube.com/",
            "Cookie": YouTubeCookies.requestCookies(cookies),
            "X-Goog-AuthUser": "0",
        ]
        if let authorization = YouTubeCookies.authHeader(cookies) {
            headers["Authorization"] = authorization
        }

        let (code, data) = try await YouTubeHttp.request(
            url: browseUrl,
            method: "POST",
            body: body,
            headers: headers
        )

        if code == 401 || code == 403 {
            let snippet = (String(data: data, encoding: .utf8) ?? "")
                .replacingOccurrences(of: "\n", with: " ")
                .prefix(200)
            Diag.shared.w(
                "YouTubeAccount",
                "browse HTTP \(code) cookies=\(YouTubeCookies.cookieNames(cookies)) body=\(snippet)"
            )
            throw YouTubeAuthError("Your Google session expired. Sign in again.")
        }
        if !(200...299).contains(code) {
            throw YouTubeError("YouTube Music request failed (HTTP \(code)).")
        }
        guard let json = YouTubeHttp.jsonObject(data) else {
            throw YouTubeError("Unexpected response from YouTube Music. Try again.")
        }
        return json
    }

    private static func defaultVersion() -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "UTC")
        formatter.dateFormat = "yyyyMMdd"
        return "1." + formatter.string(from: Date()) + ".01.00"
    }

    // MARK: - Playlist cards

    private static func collectPlaylistCards(
        _ value: Any,
        into out: inout [String: YouTubePlaylist]
    ) {
        if let dict = value as? [String: Any] {
            let card = (dict["musicTwoRowItemRenderer"] as? [String: Any]) ??
                (dict["musicResponsiveListItemRenderer"] as? [String: Any])
            if let card, let playlist = parsePlaylistCard(card) {
                out[playlist.id] = playlist
            }
            for (_, child) in dict {
                collectPlaylistCards(child, into: &out)
            }
        } else if let array = value as? [Any] {
            for child in array {
                collectPlaylistCards(child, into: &out)
            }
        }
    }

    private static func parsePlaylistCard(_ item: [String: Any]) -> YouTubePlaylist? {
        guard let browseId = findBrowseId(item) else { return nil }
        let id = browseId.hasPrefix("VL") ? String(browseId.dropFirst(2)) : browseId
        guard let cleanId = id.nilIfBlank else { return nil }
        guard let title = runsText(item["title"]) ?? flexText(item, index: 0).nilIfBlank else {
            return nil
        }
        let subtitle = runsText(item["subtitle"]) ?? flexText(item, index: 1)
        return YouTubePlaylist(
            id: cleanId,
            title: title,
            channelTitle: subtitle,
            thumbnailUrl: largestThumbnail(item),
            tracks: []
        )
    }

    // MARK: - Track cards

    private static func collectTrackCards(
        _ value: Any?,
        into out: inout [String: YouTubeTrack]
    ) {
        if let dict = value as? [String: Any] {
            if let item = dict["musicResponsiveListItemRenderer"] as? [String: Any],
               let track = parseTrackCard(item, position: out.count) {
                out[track.videoId] = track
            }
            for (_, child) in dict {
                collectTrackCards(child, into: &out)
            }
        } else if let array = value as? [Any] {
            for child in array {
                collectTrackCards(child, into: &out)
            }
        }
    }

    private static func parseTrackCard(_ item: [String: Any], position: Int) -> YouTubeTrack? {
        let fallbackId = jsonString((item["playlistItemData"] as? [String: Any])?["videoId"])
        guard let videoId = fallbackId.nilIfBlank ?? findVideoId(item) else { return nil }
        let title = flexText(item, index: 0).nilIfBlank ?? "Untitled"
        let artist = flexText(item, index: 1).nilIfBlank ?? "YouTube Music"
        let fixed = fixedText(item)
        let second = flexText(item, index: 2)
        let first = flexText(item, index: 1)
        let durationText: String
        if fixed.contains(":") {
            durationText = fixed
        } else if second.contains(":") {
            durationText = second
        } else if first.contains(":") {
            durationText = first
        } else {
            durationText = ""
        }
        return YouTubeTrack(
            videoId: videoId,
            title: title,
            artist: artist,
            position: position,
            durationMs: parseDurationMs(durationText),
            thumbnailUrl: largestThumbnail(item)
        )
    }

    // MARK: - Recursive response parsing

    private static func findBrowseId(_ value: Any?) -> String? {
        if let dict = value as? [String: Any] {
            if let endpoint = dict["browseEndpoint"] as? [String: Any] {
                let id = jsonString(endpoint["browseId"])
                if id.hasPrefix("VL") && id.count > 2 { return id }
            }
            for (_, child) in dict {
                if let found = findBrowseId(child) { return found }
            }
        } else if let array = value as? [Any] {
            for child in array {
                if let found = findBrowseId(child) { return found }
            }
        }
        return nil
    }

    private static func findVideoId(_ value: Any?) -> String? {
        if let dict = value as? [String: Any] {
            if let endpoint = dict["watchEndpoint"] as? [String: Any] {
                if let id = jsonString(endpoint["videoId"]).nilIfBlank { return id }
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

    private static func findContinuation(_ value: Any?) -> String? {
        if let dict = value as? [String: Any] {
            if let command = dict["continuationCommand"] as? [String: Any],
               let token = jsonString(command["token"]).nilIfBlank {
                return token
            }
            if let data = dict["nextContinuationData"] as? [String: Any],
               let token = jsonString(data["continuation"]).nilIfBlank {
                return token
            }
            for (_, child) in dict {
                if let found = findContinuation(child) { return found }
            }
        } else if let array = value as? [Any] {
            for child in array {
                if let found = findContinuation(child) { return found }
            }
        }
        return nil
    }

    private static func findPlaylistShelf(_ value: Any?) -> [String: Any]? {
        if let dict = value as? [String: Any] {
            if let shelf = dict["musicPlaylistShelfRenderer"] as? [String: Any] {
                return shelf
            }
            for (_, child) in dict {
                if let found = findPlaylistShelf(child) { return found }
            }
        } else if let array = value as? [Any] {
            for child in array {
                if let found = findPlaylistShelf(child) { return found }
            }
        }
        return nil
    }

    private static func findKeyValue(_ value: Any?, key: String) -> String? {
        if let dict = value as? [String: Any] {
            if jsonString(dict["key"]) == key, let raw = dict["value"] {
                return jsonString(raw)
            }
            for (_, child) in dict {
                if let found = findKeyValue(child, key: key) { return found }
            }
        } else if let array = value as? [Any] {
            for child in array {
                if let found = findKeyValue(child, key: key) { return found }
            }
        }
        return nil
    }

    /// True when Google treated the request as the signed-in account.
    private static func signedInFlag(_ page: [String: Any]) -> String? {
        let ytLi = findKeyValue(page, key: "yt_li")
        let loggedIn = findKeyValue(page, key: "logged_in")
        if ytLi == "1" || loggedIn == "1" { return "1" }
        if ytLi == "0" || loggedIn == "0" { return "0" }
        return nil
    }

    private static func runsText(_ root: Any?) -> String? {
        guard let root = root as? [String: Any] else { return nil }
        if let simple = jsonString(root["simpleText"]).nilIfBlank { return simple }
        guard let runs = root["runs"] as? [[String: Any]] else { return nil }
        let text = runs.map { jsonString($0["text"]) }.joined()
        return text.nilIfBlank
    }

    private static func flexText(_ item: [String: Any], index: Int) -> String {
        guard let columns = item["flexColumns"] as? [[String: Any]],
              index < columns.count,
              let renderer = columns[index]["musicResponsiveListItemFlexColumnRenderer"] as? [String: Any] else {
            return ""
        }
        return runsText(renderer["text"]) ?? ""
    }

    private static func fixedText(_ item: [String: Any]) -> String {
        guard let columns = item["fixedColumns"] as? [[String: Any]] else { return "" }
        for column in columns {
            guard let renderer = column["musicResponsiveListItemFixedColumnRenderer"] as? [String: Any] else {
                continue
            }
            if let text = runsText(renderer["text"]) { return text }
        }
        return ""
    }

    private static func largestThumbnail(_ value: Any?) -> String? {
        var best: String? = nil
        var bestWidth = -1

        func walk(_ node: Any?) {
            if let dict = node as? [String: Any] {
                let width = jsonInt(dict["width"])
                let url = jsonString(dict["url"])
                if !url.trimmed.isEmpty && width >= bestWidth {
                    best = url
                    bestWidth = width
                }
                for (_, child) in dict { walk(child) }
            } else if let array = node as? [Any] {
                for child in array { walk(child) }
            }
        }

        walk(value)
        return best
    }

    private static func parseDurationMs(_ text: String) -> Double {
        let parts = text.trimmed.split(separator: ":", omittingEmptySubsequences: false)
        if parts.count < 2 { return 0 }
        var seconds = 0.0
        for part in parts {
            let digits = part.filter { $0.isNumber }
            guard let value = Double(digits) else { return 0 }
            seconds = seconds * 60 + value
        }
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
