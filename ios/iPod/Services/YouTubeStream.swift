import Foundation

/// Resolves a fresh, playable audio stream for a YouTube video id.
///
/// Playback uses the VISIONOS InnerTube player client, which returns direct
/// audio URLs once the session has been primed by the watch page. No account
/// is required, and nothing is downloaded or cached: every track resolves a
/// new URL that AVPlayer streams. AAC formats (itag 140/139) are preferred
/// because AVPlayer decodes them natively.
actor YouTubeSourceResolver {

    static let shared = YouTubeSourceResolver()

    private static let browserUA = YouTubeHttp.userAgent
    private static let visionUA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 " +
        "(KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    private static let visionClient = "VISIONOS"
    private static let visionVersion = "1.02"
    private static let visionClientId = "101"

    private let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = true
        config.httpCookieAcceptPolicy = .always
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 25
        config.timeoutIntervalForResource = 40
        return URLSession(configuration: config)
    }()

    private var visitorData = ""
    private var primed = false

    private init() {}

    // MARK: - Public entry

    func resolve(videoId: String, forceDirect: Bool = false) async throws -> RemoteAudio {
        let id = videoId.trimmed
        guard !id.isEmpty else {
            throw YouTubeError("Missing YouTube track id.")
        }
        if !primed {
            await prime(id)
        }
        do {
            return try await play(id)
        } catch StreamFailure.botCheck {
            primed = false
            await prime(id)
            do {
                return try await play(id)
            } catch StreamFailure.botCheck {
                throw YouTubeError(
                    "YouTube is asking for verification for this track. " +
                    "Try again later, or open it in the YouTube Music app."
                )
            }
        }
    }

    // MARK: - Session priming

    private func prime(_ videoId: String) async {
        let watch =
            "https://www.youtube.com/watch?v=\(videoId)&bpctr=9999999999&has_verified=1"
        if let response = try? await send(
            url: watch,
            method: "GET",
            body: nil,
            headers: [
                "User-Agent": Self.browserUA,
                "Accept-Language": "en-us,en;q=0.5",
            ]
        ), (200...299).contains(response.0) {
            if let raw = firstMatch("\"visitorData\"\\s*:\\s*\"([^\"]+)\"", in: response.1) {
                visitorData = unescapeJson(raw)
            }
        }
        // Even if the watch page failed, try the player once; cookies collected
        // by other requests are often enough.
        primed = true
    }

    // MARK: - Player request

    private func play(_ videoId: String) async throws -> RemoteAudio {
        let body: [String: Any] = [
            "context": [
                "client": [
                    "clientName": Self.visionClient,
                    "clientVersion": Self.visionVersion,
                    "deviceMake": "Apple",
                    "deviceModel": "RealityDevice17,1",
                    "userAgent": Self.visionUA,
                    "osName": "visionOS",
                    "osVersion": "26.5.23O471",
                    "hl": "en",
                    "timeZone": "UTC",
                    "utcOffsetMinutes": 0,
                ],
            ],
            "videoId": videoId,
            "playbackContext": [
                "contentPlaybackContext": [
                    "html5Preference": "HTML5_PREF_WANTS",
                ],
            ],
            "contentCheckOk": true,
            "racyCheckOk": true,
        ]
        guard let payload = try? JSONSerialization.data(withJSONObject: body) else {
            throw YouTubeError("Couldn't prepare the playback request.")
        }

        let (code, text) = try await send(
            url: "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            method: "POST",
            body: payload,
            headers: [
                "Content-Type": "application/json",
                "User-Agent": Self.visionUA,
                "X-Youtube-Client-Name": Self.visionClientId,
                "X-Youtube-Client-Version": Self.visionVersion,
                "X-Goog-Visitor-Id": visitorData,
                "Origin": "https://www.youtube.com",
                "Accept-Language": "en-US,en;q=0.9",
            ]
        )
        if code == 403 || code == 429 {
            throw StreamFailure.botCheck
        }
        guard (200...299).contains(code) else {
            throw YouTubeError("YouTube playback request failed (HTTP \(code)).")
        }
        guard let json = YouTubeHttp.jsonObject(Data(text.utf8)) else {
            throw YouTubeError("Unexpected response from YouTube. Try again.")
        }

        let status = json["playabilityStatus"] as? [String: Any]
        let state = jsonString(status?["status"])
        let reason = jsonString(status?["reason"])
        if state != "OK" {
            if state == "LOGIN_REQUIRED" ||
                reason.localizedCaseInsensitiveContains("not a bot") ||
                reason.localizedCaseInsensitiveContains("sign in") {
                throw StreamFailure.botCheck
            }
            throw YouTubeError(friendlyPlaybackError(state: state, reason: reason))
        }

        guard let streaming = json["streamingData"] as? [String: Any] else {
            throw YouTubeError("YouTube did not return an audio stream for this track.")
        }
        let formatList =
            (streaming["adaptiveFormats"] as? [[String: Any]]) ??
            (streaming["formats"] as? [[String: Any]]) ??
            []
        let audio = formatList.filter {
            jsonString($0["mimeType"]).hasPrefix("audio/")
        }
        guard !audio.isEmpty else {
            throw YouTubeError("YouTube did not offer an audio stream for this track.")
        }
        let direct = audio.filter { !jsonString($0["url"]).trimmed.isEmpty }
        guard !direct.isEmpty else {
            throw YouTubeError(
                "YouTube returned a protected audio stream for this track. " +
                "Open it in the YouTube Music app instead."
            )
        }

        // AAC first for AVPlayer compatibility; then any other audio format.
        let preferred = [140, 139, 251, 250, 249]
        let chosen = preferred.compactMap { itag in
            direct.first { jsonInt($0["itag"]) == itag }
        }.first ?? direct.max {
            jsonInt($0["bitrate"]) < jsonInt($1["bitrate"])
        }!

        let details = json["videoDetails"] as? [String: Any]
        let title = jsonString(details?["title"]).nilIfBlank ?? "YouTube Music"
        let artist = jsonString(details?["author"]).nilIfBlank ?? "YouTube Music"
        let lengthMs: Double
        if let seconds = Double(jsonString(details?["lengthSeconds"])), seconds > 0 {
            lengthMs = seconds * 1000.0
        } else {
            lengthMs = jsonDouble(chosen["approxDurationMs"])
        }

        var thumbnail: String? = nil
        if let thumbs = (details?["thumbnail"] as? [String: Any])?["thumbnails"] as? [[String: Any]] {
            for thumb in thumbs {
                if let url = jsonString(thumb["url"]).nilIfBlank {
                    thumbnail = url
                }
            }
        }
        if thumbnail == nil {
            thumbnail = "https://i.ytimg.com/vi/\(videoId)/hqdefault.jpg"
        }

        return RemoteAudio(
            url: jsonString(chosen["url"]),
            durationMs: lengthMs,
            title: title,
            artist: artist,
            thumbnailUrl: thumbnail
        )
    }

    // MARK: - Errors

    private enum StreamFailure: Error {
        case botCheck
    }

    private func friendlyPlaybackError(state: String, reason: String) -> String {
        let text = reason.nilIfBlank ?? state
        let lower = text.lowercased()
        if lower.contains("age") {
            return "This track has an age restriction. Open it in the YouTube Music app."
        }
        if lower.contains("region") || lower.contains("country") {
            return "This track isn't available in your region."
        }
        if lower.contains("private") {
            return "This track is private or was removed."
        }
        if lower.contains("unavailable") {
            return "This track is unavailable. It may have been removed."
        }
        return "YouTube can't play this track: \(text)"
    }

    // MARK: - HTTP

    private func send(
        url: String,
        method: String,
        body: Data?,
        headers: [String: String]
    ) async throws -> (Int, String) {
        guard let target = URL(string: url) else {
            throw YouTubeError("Invalid YouTube request URL.")
        }
        var request = URLRequest(url: target)
        request.httpMethod = method
        request.httpBody = body
        request.timeoutInterval = 25
        for (name, value) in headers where !value.isEmpty {
            request.setValue(value, forHTTPHeaderField: name)
        }
        if let body = body {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        do {
            let (data, response) = try await session.data(for: request)
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            return (code, String(data: data, encoding: .utf8) ?? "")
        } catch let error as URLError where error.code == .timedOut {
            throw YouTubeError("YouTube took too long to respond. Check your connection and try again.")
        } catch {
            throw YouTubeError("Can't reach YouTube. Check your internet connection.")
        }
    }

    // MARK: - Small parsing helpers

    private func unescapeJson(_ value: String) -> String {
        value
            .replacingOccurrences(of: "\\u003d", with: "=")
            .replacingOccurrences(of: "\\u0026", with: "&")
            .replacingOccurrences(of: "\\/", with: "/")
    }

    private func firstMatch(_ pattern: String, in text: String) -> String? {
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
