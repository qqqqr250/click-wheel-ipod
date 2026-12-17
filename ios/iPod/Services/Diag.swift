import Foundation
import UIKit

/// Keeps a short rolling playback log so the Diagnostics screen can show and
/// share what happened without a computer.
final class Diag {
    static let shared = Diag()

    private let lock = NSLock()
    private var lines: [String] = []
    private let limit = 400
    private let formatter: DateFormatter
    private let defaults = UserDefaults.standard

    private(set) var crashedOnLastLaunch = false

    private init() {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "HH:mm:ss.SSS"
        formatter = f
    }

    func i(_ tag: String, _ message: String) { append(tag, message) }
    func w(_ tag: String, _ message: String) { append(tag, message) }
    func e(_ tag: String, _ message: String) { append(tag, message) }

    private func append(_ tag: String, _ message: String) {
        lock.lock()
        let stamp = formatter.string(from: Date())
        lines.append("\(stamp) \(tag): \(message)")
        if lines.count > limit {
            lines.removeFirst(lines.count - limit)
        }
        lock.unlock()
        NSLog("[iPod] %@: %@", tag, message)
    }

    func recent() -> [String] {
        lock.lock()
        defer { lock.unlock() }
        return lines
    }

    /// Call once at launch. If the previous launch never reached a clean
    /// background transition, remember that so the Diagnostics row can say so.
    func markLaunchStarted() {
        let previousActive = defaults.bool(forKey: "diag.launch_active")
        crashedOnLastLaunch = previousActive
        defaults.set(previousActive, forKey: "diag.previous_launch_unclean")
        defaults.set(true, forKey: "diag.launch_active")
    }

    func markCleanExit() {
        defaults.set(false, forKey: "diag.launch_active")
    }

    func webViewVersion() -> String {
        "WKWebView (WebKit)"
    }

    func report() -> String {
        let device = UIDevice.current
        var out = ""
        out += "iPod \(AppInfo.version) (\(AppInfo.build)) — iOS\n"
        out += "\(device.model) · \(device.systemName) \(device.systemVersion)\n"
        out += "System WebView \(webViewVersion())\n"
        if crashedOnLastLaunch {
            out += "\n--- last launch ---\n"
            out += "The previous launch ended unexpectedly.\n"
        }
        out += "\n--- playback log ---\n"
        let captured = recent()
        if captured.isEmpty {
            out += "(nothing logged yet)\n"
        } else {
            for line in captured { out += line + "\n" }
        }
        return out
    }
}
