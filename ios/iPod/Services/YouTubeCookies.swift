import Foundation
import Security
import WebKit
import CryptoKit

/// Stores and inspects the user's YouTube Music web session.
///
/// The cookie header lives in the Keychain with
/// `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`, so it is not included in
/// backups or transferred to another device. It is only ever sent to
/// music.youtube.com / youtube.com endpoints, never to other hosts.
enum YouTubeCookies {

    private static let keychainAccount = "youtube_account_cookies"
    private static let expiredKey = "youtube_account.expired"
    private static let defaults = UserDefaults.standard

    static let signInStartUrl =
        "https://accounts.google.com/ServiceLogin?service=youtube" +
        "&continue=https%3A%2F%2Fmusic.youtube.com%2F"

    static let signInUserAgent =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 " +
        "(KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

    // MARK: - Cookie header helpers

    static func cookieValue(_ cookies: String, name: String) -> String? {
        for part in cookies.split(separator: ";") {
            let trimmed = part.trimmingCharacters(in: .whitespacesAndNewlines)
            guard let eq = trimmed.firstIndex(of: "=") else { continue }
            let key = trimmed[..<eq].trimmingCharacters(in: .whitespaces)
            if key == name {
                let value = trimmed[trimmed.index(after: eq)...]
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                return value.isEmpty ? nil : value
            }
        }
        return nil
    }

    /// A real Google web session has LOGIN_INFO plus at least one SAPISID
    /// variant. Rotated SAPISID cookies without LOGIN_INFO do not count.
    static func hasSession(_ cookies: String) -> Bool {
        guard cookieValue(cookies, name: "LOGIN_INFO") != nil else { return false }
        return cookieValue(cookies, name: "SAPISID") != nil ||
            cookieValue(cookies, name: "__Secure-1PAPISID") != nil ||
            cookieValue(cookies, name: "__Secure-3PAPISID") != nil
    }

    /// Cookie names only, for diagnostics; never logs session values.
    static func cookieNames(_ cookies: String) -> String {
        cookies.split(separator: ";")
            .map { part -> String in
                let trimmed = part.trimmingCharacters(in: .whitespacesAndNewlines)
                if let eq = trimmed.firstIndex(of: "=") {
                    return String(trimmed[..<eq]).trimmingCharacters(in: .whitespaces)
                }
                return trimmed
            }
            .filter { !$0.isEmpty }
            .joined(separator: ",")
    }

    static func isYouTubeDomain(_ domain: String) -> Bool {
        let d = domain.lowercased()
        return d == "youtube.com" || d.hasSuffix(".youtube.com")
    }

    static func requestCookies(_ cookies: String) -> String {
        if cookieValue(cookies, name: "SOCS") != nil { return cookies }
        return cookies.isEmpty ? "SOCS=CAI" : "\(cookies); SOCS=CAI"
    }

    /// Combined SAPISIDHASH, SAPISID1PHASH and SAPISID3PHASH authorization.
    static func authHeader(_ cookies: String) -> String? {
        let timestamp = Int(Date().timeIntervalSince1970)
        let origin = "https://music.youtube.com"

        func hash(_ value: String) -> String {
            let digest = Insecure.SHA1.hash(data: Data("\(timestamp) \(value) \(origin)".utf8))
            return digest.map { String(format: "%02x", $0) }.joined()
        }

        var parts: [String] = []
        if let primary = cookieValue(cookies, name: "SAPISID") ??
            cookieValue(cookies, name: "__Secure-3PAPISID") {
            parts.append("SAPISIDHASH \(timestamp)_\(hash(primary))")
        }
        if let v = cookieValue(cookies, name: "__Secure-1PAPISID") {
            parts.append("SAPISID1PHASH \(timestamp)_\(hash(v))")
        }
        if let v = cookieValue(cookies, name: "__Secure-3PAPISID") {
            parts.append("SAPISID3PHASH \(timestamp)_\(hash(v))")
        }
        return parts.isEmpty ? nil : parts.joined(separator: " ")
    }

    // MARK: - Saved session

    static func savedCookies() -> String {
        KeychainStore.get(keychainAccount) ?? ""
    }

    static func isExpired() -> Bool {
        defaults.bool(forKey: expiredKey) && hasSession(savedCookies())
    }

    static func isSignedIn() -> Bool {
        !isExpired() && hasSession(savedCookies())
    }

    static func hasSavedSession() -> Bool {
        hasSession(savedCookies())
    }

    static func saveCookies(_ cookies: String) {
        KeychainStore.set(cookies, account: keychainAccount)
        defaults.removeObject(forKey: expiredKey)
        Diag.shared.i("YouTubeAccount", "session saved (\(cookies.count) chars)")
    }

    static func markExpired() {
        defaults.set(true, forKey: expiredKey)
        Diag.shared.w("YouTubeAccount", "saved session rejected; marked expired")
    }

    static func clearExpired() {
        defaults.removeObject(forKey: expiredKey)
    }

    static func signOut() {
        KeychainStore.delete(keychainAccount)
        defaults.removeObject(forKey: expiredKey)
        Task { @MainActor in
            await clearAllWebViewCookies()
        }
        Diag.shared.i("YouTubeAccount", "signed out")
    }

    // MARK: - WebView cookie jar

    @MainActor
    private static func allWebViewCookies() async -> [HTTPCookie] {
        await withCheckedContinuation { continuation in
            WKWebsiteDataStore.default().httpCookieStore.getAllCookies { cookies in
                continuation.resume(returning: cookies)
            }
        }
    }

    @MainActor
    private static func setWebViewCookie(_ cookie: HTTPCookie) async {
        await withCheckedContinuation { continuation in
            WKWebsiteDataStore.default().httpCookieStore.setCookie(cookie) {
                continuation.resume()
            }
        }
    }

    @MainActor
    private static func deleteWebViewCookie(_ cookie: HTTPCookie) async {
        await withCheckedContinuation { continuation in
            WKWebsiteDataStore.default().httpCookieStore.deleteCookie(cookie) {
                continuation.resume()
            }
        }
    }

    /// Collects YouTube-scoped cookies only, keeping one entry per name.
    @MainActor
    static func harvestFromWebView() async -> String {
        let cookies = await allWebViewCookies()
        var seen: [String: String] = [:]
        var order: [String] = []
        for cookie in cookies where isYouTubeDomain(cookie.domain) {
            if seen[cookie.name] == nil {
                seen[cookie.name] = "\(cookie.name)=\(cookie.value)"
                order.append(cookie.name)
            }
        }
        return order.compactMap { seen[$0] }.joined(separator: "; ")
    }

    @MainActor
    static func restoreToWebView(_ cookies: String) async {
        let existing = await allWebViewCookies()
        let names = Set(existing.filter { isYouTubeDomain($0.domain) }.map { $0.name })
        for part in cookies.split(separator: ";") {
            let trimmed = part.trimmingCharacters(in: .whitespacesAndNewlines)
            guard let eq = trimmed.firstIndex(of: "=") else { continue }
            let name = String(trimmed[..<eq]).trimmingCharacters(in: .whitespaces)
            let value = String(trimmed[trimmed.index(after: eq)...])
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if name.isEmpty || value.isEmpty || names.contains(name) { continue }
            let properties: [HTTPCookiePropertyKey: Any] = [
                .name: name,
                .value: value,
                .domain: ".youtube.com",
                .path: "/",
                .secure: "TRUE",
                .expires: Date().addingTimeInterval(365 * 24 * 60 * 60),
            ]
            if let cookie = HTTPCookie(properties: properties) {
                await setWebViewCookie(cookie)
            }
        }
    }

    @MainActor
    static func clearAllWebViewCookies() async {
        let cookies = await allWebViewCookies()
        for cookie in cookies {
            await deleteWebViewCookie(cookie)
        }
    }

    /// Re-read cookies still held by the sign-in WebView. Returns true when a
    /// newer usable session replaced the saved copy.
    @MainActor
    static func refreshFromWebView() async -> Bool {
        let fresh = await harvestFromWebView()
        guard hasSession(fresh) else { return false }
        if fresh == savedCookies() { return false }
        saveCookies(fresh)
        Diag.shared.i("YouTubeAccount", "session refreshed from WebView")
        return true
    }

    /// Keeps the Keychain copy and the WebView cookie jar in sync on launch.
    @MainActor
    static func syncSessionOnStartup() async {
        let saved = savedCookies()
        let fresh = await harvestFromWebView()
        if hasSession(saved) && !hasSession(fresh) {
            await restoreToWebView(saved)
            Diag.shared.i("YouTubeAccount", "restored WebView cookies from saved session")
        } else if !hasSession(saved) && hasSession(fresh) {
            saveCookies(fresh)
            Diag.shared.i("YouTubeAccount", "restored saved session from WebView")
        }
    }
}

/// Tiny Keychain wrapper for one device-only secret.
private enum KeychainStore {
    private static let service = "com.ipod.player.youtube"

    static func get(_ account: String) -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &item)
        guard status == errSecSuccess, let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func set(_ value: String, account: String) {
        delete(account)
        guard let data = value.data(using: .utf8) else { return }
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
        ]
        SecItemAdd(query as CFDictionary, nil)
    }

    static func delete(_ account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
        SecItemDelete(query as CFDictionary)
    }
}
