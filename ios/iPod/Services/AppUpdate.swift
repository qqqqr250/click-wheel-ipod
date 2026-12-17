import Foundation

struct UpdateError: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

/// Checks GitHub for a newer iOS build.
///
/// iOS does not let an app download and install its own update, so this only
/// reports availability; the Update screen opens the release page on GitHub
/// (or the App Store / TestFlight when distributed there). Version checks
/// ignore Android-only releases that ship without an iOS build.
enum AppUpdate {

    private static let releasesApi =
        "https://api.github.com/repos/qqqqr250/click-wheel-ipod/releases?per_page=30"
    private static let releasesPage =
        "https://github.com/qqqqr250/click-wheel-ipod/releases"

    static func check() async throws -> UpdateState {
        guard let url = URL(string: releasesApi) else {
            throw UpdateError("Couldn't check for updates.")
        }
        var request = URLRequest(url: url)
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("iPod-iOS/\(AppInfo.version)", forHTTPHeaderField: "User-Agent")
        request.timeoutInterval = 20

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await URLSession.shared.data(for: request)
        } catch let error as URLError where error.code == .timedOut {
            throw UpdateError("GitHub took too long to respond. Try again.")
        } catch {
            throw UpdateError("Couldn't reach GitHub. Check your internet connection.")
        }
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard code == 200 else {
            if code == 403 || code == 429 {
                throw UpdateError("GitHub is busy right now. Try again in a little while.")
            }
            throw UpdateError("Couldn't check for updates (HTTP \(code)).")
        }
        guard let list = (try? JSONSerialization.jsonObject(with: data)) as? [[String: Any]] else {
            throw UpdateError("Unexpected response from GitHub.")
        }

        var newest: UpdateRelease? = nil
        for release in list {
            if jsonInt(release["draft"]) == 1 { continue }
            let rawTag = jsonString(release["tag_name"]).trimmed
            let assets = (release["assets"] as? [[String: Any]]) ?? []
            let ipaAsset = assets.first { asset in
                jsonString(asset["name"]).lowercased().hasSuffix(".ipa")
            }
            // Only releases meant for iOS count: an ios-* tag or an .ipa asset.
            let lowerTag = rawTag.lowercased()
            let isIosTag = lowerTag.hasPrefix("ios-")
            guard isIosTag || ipaAsset != nil else { continue }

            var version = rawTag
            if version.lowercased().hasPrefix("ios-") {
                version = String(version.dropFirst(4))
            }
            if version.hasPrefix("v") || version.hasPrefix("V") {
                version = String(version.dropFirst())
            }
            version = version.trimmed
            guard !version.isEmpty else { continue }
            guard isVersionNewer(version, than: AppInfo.version) else { continue }

            if let current = newest, !isVersionNewer(version, than: current.version) {
                continue
            }
            let page = jsonString(release["html_url"]).trimmed
            newest = UpdateRelease(
                version: version,
                pageUrl: page.hasPrefix("https://github.com/") ? page : releasesPage,
                assetName: ipaAsset.map { jsonString($0["name"]) } ?? "",
                sizeBytes: Int64(ipaAsset.map { jsonInt($0["size"]) } ?? 0)
            )
        }

        if let release = newest {
            return .available(release)
        }
        return .upToDate
    }

    static func releasesPageUrl() -> String {
        releasesPage
    }
}
