import UIKit

/// Short haptic for wheel steps and button presses.
@MainActor
enum WheelHaptics {
    static var enabled = true
    private static let generator = UIImpactFeedbackGenerator(style: .light)

    @discardableResult
    static func tick() -> Bool {
        guard enabled else { return true }
        generator.prepare()
        generator.impactOccurred()
        return true
    }
}
